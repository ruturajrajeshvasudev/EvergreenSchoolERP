package com.example.evergreenschool.repository.projection;

import java.time.LocalDateTime;

public interface RefreshTokenProjection {

    Long getUserId();

    LocalDateTime getExpiresAt();
}