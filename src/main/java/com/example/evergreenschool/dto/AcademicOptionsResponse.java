package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicYearStatus;

import java.util.List;

// What the year selector and the class dropdown need. Class 5 A and Class 5 B are two classes.

public record AcademicOptionsResponse(

        Long selectedYearId,
        List<YearOption> years,
        List<ClassOption> classes
) {

    public record YearOption(Long id, String yearName, AcademicYearStatus status) {
    }

    public record ClassOption(Long id, String className, String sectionName) {
    }
}
