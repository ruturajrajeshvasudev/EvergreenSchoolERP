package com.example.evergreenschool.dto;

import java.util.List;

public record GradesResponse(

        Long academicYearId,
        String yearName,

        // The highest first. Empty: the school has set none, so report cards have no grades.
        List<GradeRangeDto> grades

) {
}
