package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SetGradesRequest(

        @NotEmpty(message = "Please add the grades.")
        @Size(max = 20, message = "At most 20 grades can be saved.")
        List<@NotNull(message = "Please enter the grade.") @Valid GradeRangeDto> grades

) {
}
