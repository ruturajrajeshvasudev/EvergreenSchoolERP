package com.example.evergreenschool.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

// One fee of a structure
public record FeeAmountRequest(

        @NotNull(message = "Please select a fee type.")
        @Positive(message = "Invalid fee type ID.")
        Long feeTypeId,

        @NotNull(message = "Please enter the amount.")
        @Positive(message = "The amount must be more than 0.")
        @Digits(integer = 8, fraction = 2, message = "The amount can have at most 8 digits and 2 decimals.")
        BigDecimal amount,

        @NotNull(message = "Please select the due date.")
        LocalDate dueDate

) {
}
