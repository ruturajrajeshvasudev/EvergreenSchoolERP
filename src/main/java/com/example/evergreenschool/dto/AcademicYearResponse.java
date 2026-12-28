package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicYearStatus;

import java.time.LocalDate;

public record AcademicYearResponse(

        Long id,
        String yearName,
        String yearLabel,
        LocalDate startDate,
        LocalDate endDate,
        AcademicYearStatus status
) {
}
