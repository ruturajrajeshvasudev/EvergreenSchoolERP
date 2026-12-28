package com.example.evergreenschool.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateClassRequest(

        @NotNull(message = "Please select an academic year.")
        @Positive(message = "Invalid academic year ID.")
        Long academicYearId,

        @NotBlank(message = "Please enter a class name.")
        @Size(max = 100, message = "Class name cannot exceed 100 characters.")
        String className,

        // Left out when the class has only one section
        @Size(max = 20, message = "Section name cannot exceed 20 characters.")
        String sectionName,

        @Size(max = 50, message = "Room cannot exceed 50 characters.")
        String room,

        @NotNull(message = "Please enter the display order.")
        @Min(value = 0, message = "Display order must be 0 or more.")
        @Max(value = 1000, message = "Display order cannot be more than 1000.")
        Integer displayOrder,

        @NotNull(message = "Please enter the section capacity.")
        @Min(value = 1, message = "Section capacity must be 1 or more.")
        @Max(value = 1000, message = "Section capacity cannot be more than 1000.")
        Integer sectionCapacity,

        // Can be left out
        @Positive(message = "Invalid class teacher ID.")
        Long classTeacherId

) {
}
