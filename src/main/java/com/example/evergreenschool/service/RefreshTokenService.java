package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.RefreshTokenResult;
import com.example.evergreenschool.repository.RefreshTokenRepository;
import com.example.evergreenschool.repository.projection.RefreshTokenProjection;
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

@Service
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM =
            new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    private final long refreshTokenExpiration;

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository, @Value("${app.auth.refresh-token-expiration}") long refreshTokenExpiration) {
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


    @Transactional
    public RefreshTokenResult rotateRefreshToken(
            String oldRawToken,
            String ipAddress) {

        validateTokenFormat(oldRawToken);

        String oldTokenHash = hashToken(oldRawToken);

        RefreshTokenProjection existingToken =
                refreshTokenRepository
                        .findValidToken(oldTokenHash)
                        .orElseThrow(this::invalidTokenException);

        Long userId = existingToken.getUserId();

        LocalDateTime expiresAt = existingToken.getExpiresAt();

        String newRawToken = generateToken();

        String newTokenHash = hashToken(newRawToken);

        int updatedRows = refreshTokenRepository.rotateToken(
                userId,
                oldTokenHash,
                newTokenHash,
                ipAddress
        );

        if (updatedRows != 1) {
            throw invalidTokenException();
        }

        return new RefreshTokenResult(
                userId,
                newRawToken,
                expiresAt
        );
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


    private void validateTokenFormat(String token) {

        if (token == null
                || !token.matches("[A-Za-z0-9_-]{43}")) {

            throw invalidTokenException();
        }
    }


    private ResponseStatusException invalidTokenException() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid or expired refresh token"
        );
    }
}