package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record CreateExamRequest(

        // Left out: the current academic year
        @Positive(message = "Invalid academic year ID.")
        Long academicYearId,

        @NotBlank(message = "Please enter the name of the exam.")
        @Size(max = 100, message = "Exam name cannot exceed 100 characters.")
        String examName,

        @Size(max = 500, message = "Description cannot exceed 500 characters.")
        String description,

        @NotNull(message = "Please select the start date.")
        LocalDate startDate,

        @NotNull(message = "Please select the end date.")
        LocalDate endDate,

        // Left out: every active class of the year
        @Size(min = 1, max = 500, message = "Please select 1 to 500 classes.")
        List<@NotNull(message = "Invalid class ID.")
        @Positive(message = "Invalid class ID.") Long> classIds

) {
}
