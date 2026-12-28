package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record FeeAssignmentRequest(

        @NotEmpty(message = "Please select at least one student.")
        @Size(max = 2000, message = "At most 2000 students can be selected at once.")
        List<@NotNull(message = "Invalid student ID.") @Positive(message = "Invalid student ID.") Long> studentIds,

        @NotNull(message = "Please select an academic year.")
        @Positive(message = "Invalid academic year ID.")
        Long academicYearId,

        @NotNull(message = "Please select a fee structure.")
        @Positive(message = "Invalid fee structure ID.")
        Long feeStructureId

) {
}
