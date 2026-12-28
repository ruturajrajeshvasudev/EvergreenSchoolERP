package com.example.evergreenschool.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * A grade, from its lowest percentage up to the next grade.
 */
public record GradeRangeDto(

        @NotBlank(message = "Please enter the grade.")
        @Size(max = 10, message = "A grade cannot exceed 10 characters.")
        String grade,

        @NotNull(message = "Please enter the lowest percentage.")
        @DecimalMin(value = "0", message = "The percentage cannot be less than 0.")
        @DecimalMax(value = "100", message = "The percentage cannot be more than 100.")
        @Digits(integer = 3, fraction = 2, message = "The percentage can have at most 2 decimals.")
        BigDecimal minPercentage

) {
}
