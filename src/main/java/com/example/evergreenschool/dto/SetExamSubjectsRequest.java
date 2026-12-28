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
 * All subjects of the class that are part of the exam. A subject that is left out has no exam.
 */
public record SetExamSubjectsRequest(

        @NotEmpty(message = "Please add at least one subject.")
        @Size(max = 100, message = "At most 100 subjects can be saved at once.")
        List<@NotNull(message = "Please enter the subject.") @Valid Subject> subjects

) {

    // Theory, practical, or both
    public record Subject(

            @NotNull(message = "Please select a subject.")
            @Positive(message = "Invalid subject ID.")
            Long subjectId,

            @DecimalMin(value = "0", inclusive = false, message = "Maximum marks must be more than 0.")
            @DecimalMax(value = "1000", message = "Maximum marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Maximum marks can have at most 2 decimals.")
            BigDecimal theoryMaxMarks,

            @DecimalMin(value = "0", message = "Passing marks cannot be less than 0.")
            @DecimalMax(value = "1000", message = "Passing marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Passing marks can have at most 2 decimals.")
            BigDecimal theoryPassingMarks,

            @DecimalMin(value = "0", inclusive = false, message = "Maximum marks must be more than 0.")
            @DecimalMax(value = "1000", message = "Maximum marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Maximum marks can have at most 2 decimals.")
            BigDecimal practicalMaxMarks,

            @DecimalMin(value = "0", message = "Passing marks cannot be less than 0.")
            @DecimalMax(value = "1000", message = "Passing marks cannot be more than 1000.")
            @Digits(integer = 4, fraction = 2, message = "Passing marks can have at most 2 decimals.")
            BigDecimal practicalPassingMarks
    ) {
    }
}
