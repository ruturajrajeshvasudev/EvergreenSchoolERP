package com.example.evergreenschool.dto;

/**
 * One class and section of the current year whose class teacher is the logged-in user.
 * sectionName is null when the class has only one section.
 */
public record ClassTeacherOfResponse(

        Long classId,
        String className,
        String sectionName,
        Long academicYearId,
        String yearName

) {
}
