package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record StudentAcademicMappingRequest(

        @NotNull(message = "Please select an academic year.")
        @Positive(message = "Invalid academic year ID.")
        Long academicYearId,

        @NotNull(message = "Please select a class.")
        @Positive(message = "Invalid class ID.")
        Long classId,

        @Size(max = 20, message = "Roll number cannot exceed 20 characters.")
        String rollNumber

) {
}
