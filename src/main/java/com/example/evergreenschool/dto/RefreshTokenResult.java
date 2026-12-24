package com.example.evergreenschool.dto;

import java.time.LocalDateTime;

public record RefreshTokenResult(Long userId, String refreshToken, LocalDateTime expiresAt) {
}