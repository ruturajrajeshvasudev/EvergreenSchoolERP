package com.example.evergreenschool.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private static final String SESSION_VERSION = "sessionVersion";

    private final SecretKey signingKey;

    private final long accessTokenExpiration;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,


            @Value("${app.jwt.access-token-expiration}")
            long accessTokenExpiration) {

        this.signingKey = Keys.hmacShaKeyFor(
                Decoders.BASE64.decode(secret)
        );

        this.accessTokenExpiration = accessTokenExpiration;
    }


    public String generateAccessToken(
            Long userId,
            String username,
            Long schoolId,
            long sessionVersion) {

        long now = System.currentTimeMillis();

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .issuer("evergreen-school")
                .claim("username", username)
                .claim("schoolId", schoolId)
                .claim(SESSION_VERSION, sessionVersion)
                .claim("type", "ACCESS")
                .issuedAt(new Date(now))
                .expiration(
                        new Date(now + accessTokenExpiration)
                )
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }


    public Claims validateAccessToken(String token) {

        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer("evergreen-school")
                .require("type", "ACCESS")
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getSubject() == null
                || claims.getExpiration() == null
                || claims.getIssuedAt() == null) {

            throw new IllegalArgumentException(
                    "Invalid access token"
            );
        }

        return claims;
    }


    public AccessToken readAccessToken(String token) {

        Claims claims = validateAccessToken(token);

        Long sessionVersion =
                claims.get(SESSION_VERSION, Long.class);

        // Tokens made before session versions existed belong to version 0
        return new AccessToken(
                Long.valueOf(claims.getSubject()),
                sessionVersion == null ? 0 : sessionVersion
        );
    }


    public record AccessToken(Long userId, long sessionVersion) {
    }


    public long getExpirationInSeconds() {

        return accessTokenExpiration / 1000;
    }
}