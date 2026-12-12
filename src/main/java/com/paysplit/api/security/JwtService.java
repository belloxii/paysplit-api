package com.paysplit.api.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMillis;
    @Value("${app.jwt.remember-me-expiration-ms:2592000000}") private long rememberMeExpirationMillis;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms:3600000}") long expirationMillis) {
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMillis = expirationMillis;
    }

    public String issueToken(UserDetails user) {
        return issueToken(user, false);
    }

    public String issueToken(UserDetails user, boolean rememberMe) {
        Instant now = Instant.now();
        long tokenLifetime = getExpirationMillis(rememberMe);
        return Jwts.builder()
                .subject(user.getUsername())
                .issuedAt(Date.from(now))
                .claim("issuedAtMillis", now.toEpochMilli())
                .expiration(Date.from(now.plusMillis(tokenLifetime)))
                .signWith(signingKey)
                .compact();
    }

    public String extractUsername(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getSubject();
    }

    public Instant extractIssuedAt(String token) {
        Claims claims = Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token).getPayload();
        Long exactMillis = claims.get("issuedAtMillis", Long.class);
        return exactMillis == null ? claims.getIssuedAt().toInstant() : Instant.ofEpochMilli(exactMillis);
    }

    public boolean isTokenValid(String token, UserDetails user) {
        return user.getUsername().equals(extractUsername(token));
    }

    public long getExpirationMillis() {
        return expirationMillis;
    }

    public long getExpirationMillis(boolean rememberMe) {
        return rememberMe ? rememberMeExpirationMillis : expirationMillis;
    }
}
