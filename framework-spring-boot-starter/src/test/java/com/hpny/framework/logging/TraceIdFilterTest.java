package com.hpny.framework.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void acceptsBoundaryLengthIdsAndRejectsUnsafeOrOverlongInput() throws Exception {
        TraceIdFilter filter = new TraceIdFilter(new FrameworkLogProperties().getTraceId());
        String eight = "a1b2c3d4";
        String sixtyFour = "x".repeat(64);

        assertEquals(eight, traceFor(filter, eight));
        assertEquals(sixtyFour, traceFor(filter, sixtyFour));
        assertTrue(traceFor(filter, "short12").matches("[0-9a-f]{32}"));
        assertTrue(traceFor(filter, "y".repeat(65)).matches("[0-9a-f]{32}"));
        assertTrue(traceFor(filter, "valid-header-1234\r\nX-Injected: yes").matches("[0-9a-f]{32}"));
    }

    @Test
    void restoresMdcWhenFilterChainThrows() {
        TraceIdFilter filter = new TraceIdFilter(new FrameworkLogProperties().getTraceId());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        MDC.put("traceId", "outer-trace");
        assertThrows(ServletException.class, () -> filter.doFilter(request, response, (req, res) -> {
            throw new ServletException("boom");
        }));
        assertEquals("outer-trace", MDC.get("traceId"));

        MDC.remove("traceId");
        assertThrows(ServletException.class, () -> filter.doFilter(request, response, (req, res) -> {
            throw new ServletException("boom");
        }));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void rejectsNullAndBlankConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new TraceIdFilter(null));
        FrameworkLogProperties.TraceId blankHeader = new FrameworkLogProperties().getTraceId();
        blankHeader.setHeaderName("  ");
        assertThrows(IllegalArgumentException.class, () -> new TraceIdFilter(blankHeader));
        FrameworkLogProperties.TraceId blankMdc = new FrameworkLogProperties().getTraceId();
        blankMdc.setMdcKey("");
        assertThrows(IllegalArgumentException.class, () -> new TraceIdFilter(blankMdc));
    }

    private String traceFor(TraceIdFilter filter, String incoming) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
        request.addHeader("X-Request-Id", incoming);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
        });
        assertNull(response.getHeader("X-Injected"));
        return response.getHeader("X-Request-Id");
    }
}
