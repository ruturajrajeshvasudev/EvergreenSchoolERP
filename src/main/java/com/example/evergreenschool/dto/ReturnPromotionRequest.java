package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReturnPromotionRequest(

        @NotBlank(message = "Please enter the reason.")
        @Size(max = 300, message = "The reason cannot exceed 300 characters.")
        String reason

) {
}
