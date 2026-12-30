package com.example.evergreenschool.dto;


import com.example.evergreenschool.domain.SchoolSetupStatus;
import com.example.evergreenschool.domain.SchoolStatus;
import java.time.Instant;
import java.time.LocalDate;

public record SchoolResponse(
        Long id,
        String schoolId,
        String schoolName,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String country,
        String pincode,
        String contactPerson,
        String contactNumber,
        String email,
        String website,
        String board,
        String schoolPackage,
        LocalDate activationStartDate,
        LocalDate activationEndDate,
        SchoolStatus status,
        SchoolSetupStatus setupStatus,
        Instant createdAt,
        Instant updatedAt
) {}

