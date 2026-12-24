package com.example.evergreenschool.dto;

import jakarta.validation.constraints.*;

public record UserRegistrationRequest(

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
        String password,

        @Size(max = 100)
        String schoolId,

        @Email
        @Size(max = 150)
        String email,

        @Size(max = 20)
        String mobile

) {}