package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(

        @NotBlank
        @Size(max = 100)
        String username,

        @NotBlank
        @Size(max = 72)
        String password

) {

    // Never write a password to a log
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + "]";
    }
}
