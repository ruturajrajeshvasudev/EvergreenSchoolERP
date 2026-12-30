package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.Set;

public record UpdateSchoolModulesRequest(

        @NotNull(message = "Please provide the purchased modules.")
        Set<@NotNull(message = "Module ID is required.")
        @Positive(message = "Invalid module ID.")
                Long> moduleIds

) {
}
