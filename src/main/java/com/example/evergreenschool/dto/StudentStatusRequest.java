package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StudentStatus;
import jakarta.validation.constraints.NotNull;

public record StudentStatusRequest(

        @NotNull(message = "Please select a status.")
        StudentStatus status

) {
}
