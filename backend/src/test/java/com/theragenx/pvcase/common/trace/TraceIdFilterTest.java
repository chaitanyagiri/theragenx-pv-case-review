package com.theragenx.pvcase.common.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    void setsMdcAndHeaderDuringRequestAndClearsMdcAfter() throws Exception {
        var response = new MockHttpServletResponse();
        var seenInChain = new AtomicReference<String>();
        FilterChain chain = (req, res) -> seenInChain.set(MDC.get(TraceConstants.MDC_TRACE_ID));

        filter.doFilter(new MockHttpServletRequest(), response, chain);

        assertNotNull(seenInChain.get(), "trace_id must be in MDC while the chain runs");
        assertEquals(seenInChain.get(), response.getHeader(TraceConstants.TRACE_ID_HEADER),
                "response header must carry the same trace_id");
        assertNull(MDC.get(TraceConstants.MDC_TRACE_ID),
                "MDC must be cleared after the request (pooled threads)");
    }

    @Test
    void clearsMdcEvenWhenChainThrows() {
        FilterChain chain = (req, res) -> {
            throw new ServletException("boom");
        };

        assertThrows(ServletException.class,
                () -> filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain));

        assertNull(MDC.get(TraceConstants.MDC_TRACE_ID),
                "MDC must be cleared even on failure — otherwise the id leaks to the next request on this thread");
    }
}
