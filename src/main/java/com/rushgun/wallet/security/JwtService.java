package com.rushgun.wallet.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Locale;

@Service
public class JwtService {

    private static final String TOKEN_VERSION_CLAIM = "tv";

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT secret must not be blank");
        }
        if (expirationMs <= 0) {
            throw new IllegalArgumentException("JWT expiration-ms must be greater than zero");
        }
        byte[] keyBytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes (256 bits) for HMAC-SHA");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMs = expirationMs;
    }

    public String generate(String email) {
        return generate(email, 0L);
    }

    public String generate(String email, long tokenVersion) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Subject email must not be blank");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(normalizedEmail)
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }

    public Claims parseClaims(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("JWT token must not be blank");
        }
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token.trim())
                .getPayload();
    }

    public String extractEmail(String token) {
        String subject = parseClaims(token).getSubject();
        if (subject == null || subject.isBlank()) {
            throw new JwtException("JWT token missing subject");
        }
        return subject;
    }

    public long extractTokenVersion(Claims claims) {
        Object raw = claims.get(TOKEN_VERSION_CLAIM);
        if (raw instanceof Number num) {
            return num.longValue();
        }
        return 0L;
    }

    public boolean valid(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            String subject = parseClaims(token).getSubject();
            return subject != null && !subject.isBlank();
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }
}
