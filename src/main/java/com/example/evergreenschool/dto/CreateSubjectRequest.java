package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateSubjectRequest(

        // The subject is added to each of these classes
        @NotEmpty(message = "Please select at least one class.")
        @Size(max = 100, message = "At most 100 classes can be selected.")
        List<@NotNull(message = "Invalid class ID.") @Positive(message = "Invalid class ID.") Long> classIds,

        @NotBlank(message = "Please enter a subject name.")
        @Size(max = 100, message = "Subject name cannot exceed 100 characters.")
        String subjectName,

        @NotBlank(message = "Please enter a subject code.")
        @Size(max = 30, message = "Subject code cannot exceed 30 characters.")
        String subjectCode,

        @Size(max = 100, message = "Department cannot exceed 100 characters.")
        String department,

        // Left out: no teacher yet
        @Positive(message = "Invalid teacher ID.")
        Long teacherId

) {
}
