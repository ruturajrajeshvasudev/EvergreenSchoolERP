package com.example.evergreenschool.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

// The part of a payment that belongs to one fee of the student
public record FeePaymentItemRequest(

        @NotNull(message = "Please select a fee.")
        @Positive(message = "Invalid fee ID.")
        Long studentFeeId,

        @NotNull(message = "Please enter the amount.")
        @Positive(message = "The amount must be more than 0.")
        @Digits(integer = 8, fraction = 2, message = "The amount can have at most 8 digits and 2 decimals.")
        BigDecimal amount

) {
}
