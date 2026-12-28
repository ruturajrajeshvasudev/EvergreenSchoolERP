package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicRecordStatus;

public record SchoolClassResponse(

        Long id,
        Long academicYearId,
        String className,
        // Null when the class has only one section
        String sectionName,
        String room,
        Integer displayOrder,
        Integer sectionCapacity,
        AcademicRecordStatus status,

        // Null when the class has no class teacher yet
        TeacherResponse classTeacher
) {
}
