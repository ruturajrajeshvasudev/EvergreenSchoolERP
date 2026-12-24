package com.example.evergreenschool.dto;

public record LoginResponse(

        String accessToken,

        String tokenType,

        long expiresIn,

        UserResponse user

) {}