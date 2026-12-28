package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AssignTeacherRequest(

        @NotNull(message = "Please select a teacher.")
        @Positive(message = "Invalid teacher ID.")
        Long teacherId

) {
}
