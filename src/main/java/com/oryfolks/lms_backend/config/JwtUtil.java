package com.oryfolks.lms_backend.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;

@Component
public class JwtUtil {

    @org.springframework.beans.factory.annotation.Value("${app.jwt.secret:mySuperSecretKeyForJwtSigningWhichIsAtLeast512BitsLongSoItCanHandleAnyIncomingTokensWithoutCrashingJJWTParser1234567890!}")
    private String jwtSecret;

    private Key getSigningKey() {
        return Keys.hmacShaKeyFor(jwtSecret.getBytes());
    }

    public String generateToken(
            Long userId,
            String username,
            String role) {

        return Jwts.builder()

                // Username
                .setSubject(username)

                // Role
                .claim("role", role)

                // User ID
                .claim("userId", userId)

                // Token generated time
                .setIssuedAt(new Date())

                // Expiry time
                .setExpiration(
                        new Date(
                                System.currentTimeMillis() + 86400000))

                // Signature
                .signWith(
                        getSigningKey(),
                        SignatureAlgorithm.HS512)

                .compact();
    }

    public String extractUsername(String token) {
        return getClaims(token).getSubject();
    }

    public boolean validateToken(String token) {
        return !getClaims(token).getExpiration().before(new Date());
    }

    private Claims getClaims(String token) {
        return Jwts.parserBuilder() // Use parserBuilder instead of parser()
                .setSigningKey(getSigningKey()) // Set the signing key as a Key object
                .build() // Build the parser
                .parseClaimsJws(token) // Parse the JWT
                .getBody(); // Get the Claims
    }
}
