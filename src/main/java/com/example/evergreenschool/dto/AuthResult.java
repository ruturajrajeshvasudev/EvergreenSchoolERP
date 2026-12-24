package com.example.evergreenschool.dto;

import java.time.LocalDateTime;

public record AuthResult(

        LoginResponse response,

        String refreshToken,

        LocalDateTime refreshTokenExpiresAt

) {}