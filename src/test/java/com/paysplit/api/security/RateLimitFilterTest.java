package com.paysplit.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {
    @Test
    void limitsAuthenticationAttemptsByClientAddress() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();

        for (int attempt = 0; attempt < 10; attempt++) {
            MockHttpServletRequest request = request("/api/v1/auth/login");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(200, response.getStatus());
        }

        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("/api/v1/auth/login"), limited, new MockFilterChain());
        assertEquals(429, limited.getStatus());
        assertEquals("10", limited.getHeader("X-RateLimit-Limit"));
        assertEquals("0", limited.getHeader("X-RateLimit-Remaining"));
    }

    @Test
    void doesNotRateLimitProviderWebhooks() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int attempt = 0; attempt < 20; attempt++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("/api/v1/webhooks/flutterwave"), response, new MockFilterChain());
            assertEquals(200, response.getStatus());
        }
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("192.0.2.10");
        return request;
    }
}
