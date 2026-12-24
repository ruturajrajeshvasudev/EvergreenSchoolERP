package com.example.evergreenschool.security;

public record AuthenticatedUser(

        Long userId,

        String username,

        String schoolId

) {
}