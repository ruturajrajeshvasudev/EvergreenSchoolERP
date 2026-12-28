package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminRegistrationRequest(

        @NotBlank
        @Size(max = 100)
        String firstName,

        @NotBlank
        @Size(max = 100)
        String lastName,

        @NotBlank
        @Size(max = 100)
        String username,

        @NotBlank
        @Size(min = 12, max = 72)
        String password

) {

    // Never write a password to a log
    @Override
    public String toString() {
        return "AdminRegistrationRequest[username=" + username + "]";
    }
}
