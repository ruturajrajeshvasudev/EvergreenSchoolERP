package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AcademicRecordStatus;

public record SubjectResponse(

        Long id,
        Long classId,
        String className,
        String sectionName,
        String subjectName,
        String subjectCode,
        String department,
        AcademicRecordStatus status,
        // Null when the subject has no teacher yet
        TeacherResponse teacher
) {
}
