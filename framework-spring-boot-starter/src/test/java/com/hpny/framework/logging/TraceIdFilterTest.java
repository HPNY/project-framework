package com.hpny.framework.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceIdFilterTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void reusesValidIncomingTraceIdAndRestoresMdc() throws Exception {
        FrameworkLogProperties properties = new FrameworkLogProperties();
        TraceIdFilter filter = new TraceIdFilter(properties.getTraceId());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
        request.addHeader("X-Request-Id", "client-trace-1234");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();
        FilterChain chain = (req, res) -> inside.set(MDC.get("traceId"));

        MDC.put("traceId", "outer-trace");
        filter.doFilter(request, response, chain);

        assertEquals("client-trace-1234", inside.get());
        assertEquals("client-trace-1234", response.getHeader("X-Request-Id"));
        assertEquals("outer-trace", MDC.get("traceId"));
    }

    @Test
    void replacesInvalidIncomingTraceIdAndRemovesMdcAfterRequest() throws Exception {
        FrameworkLogProperties properties = new FrameworkLogProperties();
        TraceIdFilter filter = new TraceIdFilter(properties.getTraceId());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
        request.addHeader("X-Request-Id", "short");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();
        FilterChain chain = (req, res) -> inside.set(MDC.get("traceId"));

        filter.doFilter(request, response, chain);

        assertNotNull(inside.get());
        assertNotEquals("short", inside.get());
        assertEquals(32, inside.get().length());
        assertTrue(inside.get().matches("[0-9a-f]{32}"));
        assertEquals(inside.get(), response.getHeader("X-Request-Id"));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void supportsCustomHeaderAndMdcKey() throws Exception {
        FrameworkLogProperties.TraceId traceId = new FrameworkLogProperties().getTraceId();
        traceId.setHeaderName("X-Trace");
        traceId.setMdcKey("requestId");
        TraceIdFilter filter = new TraceIdFilter(traceId);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();
        FilterChain chain = (req, res) -> inside.set(MDC.get("requestId"));

        filter.doFilter(request, response, (FilterChain) chain);

        assertNotNull(inside.get());
        assertEquals(inside.get(), response.getHeader("X-Trace"));
        assertNull(MDC.get("requestId"));
    }
}
