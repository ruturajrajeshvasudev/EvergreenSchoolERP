package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordUpdateRequest(

        @NotBlank
        String currentPassword,

        @NotBlank
        @Size(min = 12, max = 72,
                message = "Password must be between 12 and 72 characters.")
        String newPassword

) {

    // Never write a password to a log
    @Override
    public String toString() {
        return "PasswordUpdateRequest[]";
    }
}
