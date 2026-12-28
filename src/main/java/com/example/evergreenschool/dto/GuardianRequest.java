package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.GuardianRelationship;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record GuardianRequest(

        // Only for an update: the ID of an existing guardian. Without it, a new one is added.
        @Positive(message = "Invalid guardian ID.")
        Long id,

        @NotBlank(message = "Guardian name is required.")
        @Size(max = 150, message = "Guardian name cannot exceed 150 characters.")
        String guardianName,

        @NotNull(message = "Relationship is required.")
        GuardianRelationship relationship,

        @NotBlank(message = "Guardian mobile number is required.")
        @Pattern(regexp = "^\\s*$|^[+0-9\\-\\s()]{7,20}$",
                message = "Please enter a valid guardian mobile number.")
        String mobile,

        @Email(message = "Please enter a valid guardian email address.")
        @Size(max = 150, message = "Guardian email cannot exceed 150 characters.")
        String email,

        @Size(max = 100, message = "Occupation cannot exceed 100 characters.")
        String occupation,

        // Left out means false
        Boolean isPrimaryContact

) {

    public GuardianRequest {
        isPrimaryContact = Boolean.TRUE.equals(isPrimaryContact);
    }

    // Never write personal details to the logs
    @Override
    public String toString() {
        return "GuardianRequest[hidden]";
    }
}
