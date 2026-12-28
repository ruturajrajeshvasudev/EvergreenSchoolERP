package com.example.evergreenschool.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;

/**
 * A signed cookie that says "this browser logged in to this account before". It
 * only gives the browser its own count of wrong passwords. It is not a login.
 */
@Service
public class DeviceCookieService {

    public static final String COOKIE_NAME = "known_device";

    private static final String TYPE = "DEVICE";

    private static final Duration VALID_FOR = Duration.ofDays(90);

    private final SecretKey signingKey;

    private final boolean cookieSecure;


    public DeviceCookieService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.auth.cookie-secure}") boolean cookieSecure) {

        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.cookieSecure = cookieSecure;
    }


    public ResponseCookie create(Long userId) {

        // The type keeps it from ever being accepted as an access token
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim("type", TYPE)
                .expiration(new Date(System.currentTimeMillis() + VALID_FOR.toMillis()))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();

        return ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/auth/login")
                .maxAge(VALID_FOR)
                .build();
    }


    /** @return the ID of the browser, or null when it is not known for this user */
    public String findDeviceId(String cookie, Long userId) {

        if (cookie == null || cookie.isBlank()) {
            return null;
        }

        try {

            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .require("type", TYPE)
                    .build()
                    .parseSignedClaims(cookie)
                    .getPayload();

            return userId.toString().equals(claims.getSubject()) ? claims.getId() : null;

        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }
}
