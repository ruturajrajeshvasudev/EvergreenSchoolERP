package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.RefreshTokenResult;
import com.example.evergreenschool.repository.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Service
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM =
            new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    private final long refreshTokenExpiration;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${app.auth.refresh-token-expiration}") long refreshTokenExpiration) {

        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenExpiration = refreshTokenExpiration;
    }


    @Transactional
    public RefreshTokenResult createRefreshToken(
            Long userId,
            String ipAddress) {

        String rawToken = generateToken();

        String tokenHash = hashToken(rawToken);

        LocalDateTime expiresAt = LocalDateTime.now()
                .plusNanos(refreshTokenExpiration * 1_000_000L);

        refreshTokenRepository.createOrUpdateToken(
                userId,
                tokenHash,
                ipAddress,
                expiresAt
        );

        return new RefreshTokenResult(
                userId,
                rawToken,
                expiresAt
        );
    }


    // Exchanges the token for a new one. Empty if the token is not valid any more.

    @Transactional
    public Optional<String> rotateRefreshToken(String oldRawToken, String ipAddress) {

        String newRawToken = generateToken();

        int updatedRows = refreshTokenRepository.rotateToken(
                hashToken(oldRawToken),
                hashToken(newRawToken),
                ipAddress
        );

        return updatedRows == 1 ? Optional.of(newRawToken) : Optional.empty();
    }


    // Ends the session if the token was already used before. See revokeReusedToken.

    @Transactional
    public void revokeIfReused(String rawToken) {

        if (refreshTokenRepository.revokeReusedToken(hashToken(rawToken)) > 0) {
            log.warn("An old refresh token was used again. The session was ended.");
        }
    }


    @Transactional
    public void revokeByUserId(Long userId) {

        refreshTokenRepository.revokeByUserId(userId);
    }


    @Transactional
    public void revokeByToken(String rawToken) {

        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        refreshTokenRepository.revokeByTokenHash(
                hashToken(rawToken)
        );
    }


    private String generateToken() {

        byte[] randomBytes = new byte[32];

        SECURE_RANDOM.nextBytes(randomBytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);
    }


    public String hashToken(String rawToken) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    rawToken.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 algorithm unavailable",
                    exception
            );
        }
    }


    public void validateTokenFormat(String token) {

        if (token == null
                || !token.matches("[A-Za-z0-9_-]{43}")) {

            throw invalidTokenException();
        }
    }


    public ResponseStatusException invalidTokenException() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid or expired refresh token"
        );
    }
}
