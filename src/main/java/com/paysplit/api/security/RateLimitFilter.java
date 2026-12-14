package com.paysplit.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_BUCKETS = 10_000;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/webhooks/") || path.startsWith("/api/v1/health")
                || path.startsWith("/actuator/health")) {
            chain.doFilter(request, response);
            return;
        }

        Rule rule = ruleFor(path);
        if (rule == null) {
            chain.doFilter(request, response);
            return;
        }

        long now = System.currentTimeMillis();
        String client = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        Window window = windows.computeIfAbsent(client + ":" + rule.name(), ignored -> new Window(now));
        Decision decision = window.consume(now, rule.limit());
        response.setHeader("X-RateLimit-Limit", Integer.toString(rule.limit()));
        response.setHeader("X-RateLimit-Remaining", Integer.toString(decision.remaining()));
        if (!decision.allowed()) {
            long retryAfter = Math.max(1L, (decision.resetAt() - now + 999L) / 1000L);
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(retryAfter));
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many requests. Please try again later.\"}");
            return;
        }

        if (windows.size() > MAX_BUCKETS) {
            windows.entrySet().removeIf(entry -> entry.getValue().expired(now));
        }
        chain.doFilter(request, response);
    }

    private Rule ruleFor(String path) {
        if (path.equals("/api/v1/virtual-accounts/permanent")) return new Rule("permanent-virtual-account", 5);
        if (path.startsWith("/api/v1/virtual-accounts")) return new Rule("virtual-accounts", 10);
        if (path.equals("/api/v1/auth/email-verification/confirm-otp")) return new Rule("email-verification-otp", 5);
        if (path.equals("/api/v1/auth/email-verification/request")) return new Rule("email-verification-resend", 3);
        if (path.startsWith("/api/v1/auth/")) return new Rule("auth", 10);
        if (path.startsWith("/api/v1/admin/")) return new Rule("admin", 60);
        if (path.startsWith("/api/v1/transfers") || path.startsWith("/api/v1/payments")
                || path.startsWith("/api/v1/kyc") || path.startsWith("/api/v1/profile")
                || path.startsWith("/api/v1/beneficiaries")
                || path.startsWith("/api/v1/wallets") || path.startsWith("/api/v1/salary-schedule")) {
            return new Rule("sensitive-operations", 30);
        }
        return null;
    }

    private record Rule(String name, int limit) {}
    private record Decision(boolean allowed, int remaining, long resetAt) {}

    private static final class Window {
        private long startedAt;
        private int count;

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }

        private synchronized Decision consume(long now, int limit) {
            if (now - startedAt >= WINDOW_MILLIS) {
                startedAt = now;
                count = 0;
            }
            if (count >= limit) return new Decision(false, 0, startedAt + WINDOW_MILLIS);
            count++;
            return new Decision(true, Math.max(0, limit - count), startedAt + WINDOW_MILLIS);
        }

        private synchronized boolean expired(long now) {
            return now - startedAt >= WINDOW_MILLIS * 2;
        }
    }
}
