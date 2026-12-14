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

    @Test
    void permanentAccountGenerationHasItsOwnSmallRateLimitBucket() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();

        for (int attempt = 0; attempt < 5; attempt++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("/api/v1/virtual-accounts/permanent"), response, new MockFilterChain());
            assertEquals(200, response.getStatus());
            assertEquals("5", response.getHeader("X-RateLimit-Limit"));
        }

        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("/api/v1/virtual-accounts/permanent"), limited, new MockFilterChain());
        assertEquals(429, limited.getStatus());
        assertEquals("0", limited.getHeader("X-RateLimit-Remaining"));
        org.junit.jupiter.api.Assertions.assertNotNull(limited.getHeader("Retry-After"));

        // Unrelated wallet traffic has an independent bucket and cannot consume
        // the permanent-account generation allowance (or be blocked by it).
        MockHttpServletResponse wallet = new MockHttpServletResponse();
        filter.doFilter(request("/api/v1/wallets"), wallet, new MockFilterChain());
        assertEquals(200, wallet.getStatus());
        assertEquals("30", wallet.getHeader("X-RateLimit-Limit"));
    }

    @Test
    void ordinaryVirtualAccountCreationUsesSeparateBucketFromPermanentCreation() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int attempt = 0; attempt < 5; attempt++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("/api/v1/virtual-accounts/permanent"), response, new MockFilterChain());
            assertEquals(200, response.getStatus());
        }
        MockHttpServletResponse ordinary = new MockHttpServletResponse();
        filter.doFilter(request("/api/v1/virtual-accounts"), ordinary, new MockFilterChain());
        assertEquals(200, ordinary.getStatus());
        assertEquals("10", ordinary.getHeader("X-RateLimit-Limit"));
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("192.0.2.10");
        return request;
    }
}
