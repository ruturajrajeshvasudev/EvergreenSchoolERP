package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicYearStatus;

public record AcademicSummaryResponse(

        Long academicYearId,
        String yearName,
        AcademicYearStatus yearStatus,
        long classCount,
        long sectionCount,
        long subjectCount
) {
}
