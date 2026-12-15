package com.paysplit.api.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.paysplit.api.user.AppUserRepository;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;
    private final PaySplitUserDetailsService userDetailsService;
    private final AppUserRepository users;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            PaySplitUserDetailsService userDetailsService,
            AppUserRepository users) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7);
        try {
            String email = jwtService.extractUsername(token);
            if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                // One database lookup per request: the same row supplies both the principal
                // and the password-change timestamp.
                var account = users.findByEmailIgnoreCase(email)
                        .orElseThrow(() -> new org.springframework.security.core.userdetails
                                .UsernameNotFoundException("Account not found."));
                UserDetails user = userDetailsService.toUserDetails(account);
                boolean issuedAfterPasswordChange = account.getPasswordChangedAt() == null
                        || !jwtService.extractIssuedAt(token).isBefore(account.getPasswordChangedAt());
                if (!issuedAfterPasswordChange) {
                    log.warn("JWT rejected for {}: token was issued before the account password change", email);
                }
                if (jwtService.isTokenValid(token, user) && issuedAfterPasswordChange) {
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                    user, null, user.getAuthorities());
                    authentication.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        } catch (JwtException | IllegalArgumentException | AuthenticationException rejected) {
            // Never log the bearer token or its claims; only log the rejection category.
            log.warn("JWT authentication failed for {}: {}", request.getRequestURI(), rejected.getClass().getSimpleName());
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
