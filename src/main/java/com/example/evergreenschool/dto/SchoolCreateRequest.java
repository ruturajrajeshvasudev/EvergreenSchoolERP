package com.example.evergreenschool.dto;


import com.example.evergreenschool.domain.SchoolStatus;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record SchoolCreateRequest(
        @NotBlank @Size(max = 32) String schoolId,
        @NotBlank @Size(max = 200) String schoolName,
        @NotBlank @Size(max = 255) String addressLine1,
        @Size(max = 255) String addressLine2,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String state,
        @NotBlank @Size(max = 100) String country,
        @NotBlank @Size(max = 20) String pincode,
        @NotBlank @Size(max = 150) String contactPerson,
        @NotBlank @Pattern(regexp = "^[+0-9\\-\\s()]{7,25}$") String contactNumber,
        @NotBlank @Email @Size(max = 150) String email,
        @Size(max = 255) String website,
        @NotBlank @Size(max = 50) String board,
        @NotBlank @Size(max = 50) String schoolPackage,
        @NotNull LocalDate activationStartDate,
        @NotNull LocalDate activationEndDate,
        @NotNull SchoolStatus status
) {
    @AssertTrue(message = "activationEndDate must be on or after activationStartDate")
    public boolean isValidDateRange() {
        if (activationStartDate == null || activationEndDate == null) return true;
        return !activationEndDate.isBefore(activationStartDate);
    }
}

