package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record UpdateExamRequest(

        @NotBlank(message = "Please enter the name of the exam.")
        @Size(max = 100, message = "Exam name cannot exceed 100 characters.")
        String examName,

        @Size(max = 500, message = "Description cannot exceed 500 characters.")
        String description,

        @NotNull(message = "Please select the start date.")
        LocalDate startDate,

        @NotNull(message = "Please select the end date.")
        LocalDate endDate,

        // All classes that take the exam. Left out: they stay as they are.
        @Size(min = 1, max = 500, message = "Please select 1 to 500 classes.")
        List<@NotNull(message = "Invalid class ID.")
        @Positive(message = "Invalid class ID.") Long> classIds

) {
}
