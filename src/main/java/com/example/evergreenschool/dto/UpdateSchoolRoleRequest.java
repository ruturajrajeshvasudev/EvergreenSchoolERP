package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateSchoolRoleRequest(

        @NotBlank(message = "Please enter a role name.")
        @Size(max = 150,
                message = "Role name cannot exceed 150 characters.")
        String roleName,

        @NotBlank(message = "Please select a role status.")
        @Pattern(
                regexp = "ACTIVE|INACTIVE",
                message = "Role status must be ACTIVE or INACTIVE."
        )
        String status

) {
}