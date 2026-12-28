package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * The marks of one subject. Students who are left out stay as they are, so a list can be
 * saved half-filled.
 */
public record SaveExamMarksRequest(

        @NotEmpty(message = "Please enter the marks of at least one student.")
        @Size(max = 1000, message = "At most 1000 students can be saved at once.")
        List<@NotNull(message = "Please enter the student.") @Valid Mark> marks

) {

    // Only the student ID: what was saved for this student is removed again
    public record Mark(

            @NotNull(message = "Invalid student ID.")
            @Positive(message = "Invalid student ID.")
            Long studentId,

            @DecimalMin(value = "0", message = "Marks cannot be less than 0.")
            @DecimalMax(value = "1000", message = "Marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Marks can have at most 2 decimals.")
            BigDecimal theory,
            Boolean theoryAbsent,

            @DecimalMin(value = "0", message = "Marks cannot be less than 0.")
            @DecimalMax(value = "1000", message = "Marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Marks can have at most 2 decimals.")
            BigDecimal practical,
            Boolean practicalAbsent,

            // The student does not take this subject
            Boolean notApplicable
    ) {
    }
}
