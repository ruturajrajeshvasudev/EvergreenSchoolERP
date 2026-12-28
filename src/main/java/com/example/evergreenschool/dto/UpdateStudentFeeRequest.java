package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StudentFeeStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateStudentFeeRequest(

        @NotNull(message = "Please enter the amount.")
        @PositiveOrZero(message = "The amount cannot be negative.")
        @Digits(integer = 8, fraction = 2, message = "The amount can have at most 8 digits and 2 decimals.")
        BigDecimal amount,

        @NotNull(message = "Please select the due date.")
        LocalDate dueDate,

        @NotNull(message = "Please select a status.")
        StudentFeeStatus status,

        // Required when the amount differs from the fee structure, or the fee is cancelled
        @Size(max = 300, message = "Note cannot exceed 300 characters.")
        String note

) {
}
