package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UpdateSubjectRequest(

        @NotBlank(message = "Please enter a subject name.")
        @Size(max = 100, message = "Subject name cannot exceed 100 characters.")
        String subjectName,

        @NotBlank(message = "Please enter a subject code.")
        @Size(max = 30, message = "Subject code cannot exceed 30 characters.")
        String subjectCode,

        @Size(max = 100, message = "Department cannot exceed 100 characters.")
        String department,

        // Left out: no teacher
        @Positive(message = "Invalid teacher ID.")
        Long teacherId,

        @NotNull(message = "Please select a status.")
        AcademicRecordStatus status

) {
}
