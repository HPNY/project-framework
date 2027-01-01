package com.hpny.framework.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.LogSanitizer;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 用假 {@link HttpClient} 验证 {@link SanitizedHttpClient} 对底层客户端配置与生命周期的委托：
 * 所有配置访问器都应原样返回被包装客户端的配置，不能悄悄退回 JDK 默认值。
 */
class SanitizedHttpClientDelegationTest {

    private final DelegatingStubHttpClient delegate = new DelegatingStubHttpClient();
    private final SanitizedHttpClient client = new SanitizedHttpClient(
            delegate, sanitizer(), new FrameworkHttpProperties.Logging());

    @Test
    void delegatesAccessorsToWrappedClient() {
        assertSame(delegate.cookieHandlerValue, client.cookieHandler().orElseThrow());
        assertSame(delegate.connectTimeoutValue, client.connectTimeout().orElseThrow());
        assertSame(delegate.followRedirectsValue, client.followRedirects());
        assertSame(delegate.proxyValue, client.proxy().orElseThrow());
        assertSame(delegate.sslContextValue, client.sslContext());
        assertSame(delegate.sslParametersValue, client.sslParameters());
        assertSame(delegate.executorValue, client.executor().orElseThrow());
        assertSame(delegate.versionValue, client.version());
        assertSame(delegate.webSocketBuilderValue, client.newWebSocketBuilder());
        if (hasHttpClientMethod("authenticator")) {
            assertSame(delegate.authenticatorValue, client.authenticator().orElseThrow());
        }
    }

    @Test
    void passesThroughEmptyOptionals() {
        DelegatingStubHttpClient empty = new DelegatingStubHttpClient(true);
        SanitizedHttpClient emptyClient = new SanitizedHttpClient(
                empty, sanitizer(), new FrameworkHttpProperties.Logging());

        assertTrue(emptyClient.cookieHandler().isEmpty());
        assertTrue(emptyClient.connectTimeout().isEmpty());
        assertTrue(emptyClient.proxy().isEmpty());
        assertTrue(emptyClient.executor().isEmpty());
        assertTrue(emptyClient.authenticator().isEmpty());
        assertSame(empty.followRedirectsValue, emptyClient.followRedirects());
        assertSame(empty.sslContextValue, emptyClient.sslContext());
        assertSame(empty.sslParametersValue, emptyClient.sslParameters());
        assertSame(empty.versionValue, emptyClient.version());
        assertSame(empty.webSocketBuilderValue, emptyClient.newWebSocketBuilder());
    }

    @Test
    void shutdownMethodsDelegateOnlyWhenPresentOnCurrentJdk() {
        client.shutdown();
        client.shutdownNow();

        if (hasHttpClientMethod("shutdown")) {
            assertEquals(1, delegate.shutdownCalls);
            assertEquals(1, delegate.shutdownNowCalls);
        } else {
            // Java 17 的 HttpClient 没有 shutdown 方法，包装器应静默忽略
            assertEquals(0, delegate.shutdownCalls);
            assertEquals(0, delegate.shutdownNowCalls);
        }
    }

    @Test
    void awaitTerminationAndIsTerminatedDelegateOnlyWhenPresentOnCurrentJdk() throws Exception {
        assertThrows(NullPointerException.class, () -> client.awaitTermination(null));

        boolean supported = hasHttpClientMethod("awaitTermination", Duration.class);
        assertTrue(client.awaitTermination(Duration.ofSeconds(1)));
        assertEquals(supported ? 1 : 0, delegate.awaitTerminationCalls);
        if (supported) {
            assertEquals(Duration.ofSeconds(1), delegate.awaitedDuration);
        }

        assertEquals(supported, hasHttpClientMethod("isTerminated"));
        assertEquals(supported, client.isTerminated());
        assertEquals(supported ? 1 : 0, delegate.isTerminatedCalls);
    }

    @Test
    void awaitTerminationPropagatesInterruptedExceptionWhenSupported() throws Exception {
        if (!hasHttpClientMethod("awaitTermination", Duration.class)) {
            return;
        }
        delegate.interruptOnAwait = true;

        assertThrows(InterruptedException.class, () -> client.awaitTermination(Duration.ofMillis(10)));
        assertEquals(1, delegate.awaitTerminationCalls);
    }

    @Test
    void closeDelegatesToAutoCloseableDelegateAndWrapsFailures() {
        client.close();
        assertEquals(1, delegate.closeCalls);

        delegate.closeFailure = new IllegalStateException("close boom");
        IllegalStateException wrapped = assertThrows(IllegalStateException.class, client::close);
        assertSame(delegate.closeFailure, wrapped.getCause());
        assertEquals(2, delegate.closeCalls);
    }

    private static boolean hasHttpClientMethod(String name, Class<?>... parameterTypes) {
        try {
            HttpClient.class.getMethod(name, parameterTypes);
            return true;
        } catch (NoSuchMethodException ex) {
            return false;
        }
    }

    private static LogSanitizer sanitizer() {
        return new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
    }

    private static final class DelegatingStubHttpClient extends HttpClient implements AutoCloseable {

        private final CookieHandler cookieHandlerValue = mock(CookieHandler.class);
        private final Duration connectTimeoutValue = Duration.ofSeconds(7);
        private final Redirect followRedirectsValue = Redirect.ALWAYS;
        private final ProxySelector proxyValue = mock(ProxySelector.class);
        private final SSLContext sslContextValue = mock(SSLContext.class);
        private final SSLParameters sslParametersValue = new SSLParameters();
        private final Executor executorValue = Runnable::run;
        private final Version versionValue = Version.HTTP_2;
        private final WebSocket.Builder webSocketBuilderValue = mock(WebSocket.Builder.class);
        private final Authenticator authenticatorValue = mock(Authenticator.class);
        private final boolean emptyAccessors;

        private int shutdownCalls;
        private int shutdownNowCalls;
        private int awaitTerminationCalls;
        private Duration awaitedDuration;
        private int isTerminatedCalls;
        private int closeCalls;
        private boolean interruptOnAwait;
        private RuntimeException closeFailure;

        DelegatingStubHttpClient() {
            this(false);
        }

        DelegatingStubHttpClient(boolean emptyAccessors) {
            this.emptyAccessors = emptyAccessors;
        }

        @Override
        public Optional<CookieHandler> cookieHandler() {
            return emptyAccessors ? Optional.empty() : Optional.of(cookieHandlerValue);
        }

        @Override
        public Optional<Duration> connectTimeout() {
            return emptyAccessors ? Optional.empty() : Optional.of(connectTimeoutValue);
        }

        @Override
        public Redirect followRedirects() {
            return followRedirectsValue;
        }

        @Override
        public Optional<ProxySelector> proxy() {
            return emptyAccessors ? Optional.empty() : Optional.of(proxyValue);
        }

        @Override
        public SSLContext sslContext() {
            return sslContextValue;
        }

        @Override
        public SSLParameters sslParameters() {
            return sslParametersValue;
        }

        @Override
        public Optional<Executor> executor() {
            return emptyAccessors ? Optional.empty() : Optional.of(executorValue);
        }

        @Override
        public Version version() {
            return versionValue;
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            return webSocketBuilderValue;
        }

        // Java 17 的不同补丁版本对该访问器的存在性不一致，不加 @Override 以保持源码兼容。
        public Optional<Authenticator> authenticator() {
            return emptyAccessors ? Optional.empty() : Optional.of(authenticatorValue);
        }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
            throw new UnsupportedOperationException("stub");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
            throw new UnsupportedOperationException("stub");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler,
                HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            throw new UnsupportedOperationException("stub");
        }

        // 以下方法在 Java 21 的 HttpClient 上存在（close 来自 AutoCloseable）；Java 17 编译时不能加 @Override。
        public void shutdown() {
            shutdownCalls++;
        }

        public void shutdownNow() {
            shutdownNowCalls++;
        }

        public boolean awaitTermination(Duration duration) throws InterruptedException {
            awaitTerminationCalls++;
            awaitedDuration = duration;
            if (interruptOnAwait) {
                throw new InterruptedException("interrupted");
            }
            return true;
        }

        public boolean isTerminated() {
            isTerminatedCalls++;
            return true;
        }

        @Override
        public void close() {
            closeCalls++;
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }
}
