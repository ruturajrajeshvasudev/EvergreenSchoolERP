package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ChargeFrequency;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateFeeTypeRequest(

        @NotBlank(message = "Please enter a fee name.")
        @Size(max = 100, message = "Fee name cannot exceed 100 characters.")
        String feeName,

        @NotNull(message = "Please select how often the fee is charged.")
        ChargeFrequency chargeFrequency

) {
}
