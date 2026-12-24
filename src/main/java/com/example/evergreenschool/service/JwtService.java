package com.example.evergreenschool.security;

import com.example.evergreenschool.entity.User;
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


    public String generateAccessToken(User user) {

        long now = System.currentTimeMillis();

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(user.getId().toString())
                .issuer("evergreen-school")
                .claim("username", user.getUsername())
                .claim("schoolId", user.getSchoolId())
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


    public Long extractUserId(String token) {

        return Long.parseLong(
                validateAccessToken(token).getSubject()
        );
    }


    public long getExpirationInSeconds() {

        return accessTokenExpiration / 1000;
    }
}