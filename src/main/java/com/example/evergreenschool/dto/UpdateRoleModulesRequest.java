package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.Set;

public record UpdateRoleModulesRequest(

        @NotNull(message = "Please provide the selected modules.")
        Set<@NotNull(message = "Module mapping ID is required.")
        @Positive(message = "Invalid module mapping ID.")
                Long> schoolModuleMappingIds

) {
}