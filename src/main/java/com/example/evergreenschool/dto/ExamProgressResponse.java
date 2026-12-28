package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One exam, and how far each class is.
 */
public record ExamProgressResponse(

        Long id,
        String examName,
        String description,
        LocalDate startDate,
        LocalDate endDate,
        ExamStatus status,
        Long academicYearId,
        String yearName,
        List<ClassProgress> classes

) {

    // The class is ready to be locked when marksEntered is the same as marksExpected
    public record ClassProgress(

            Long classId,
            String className,
            String sectionName,
            TeacherResponse classTeacher,
            ExamClassStatus status,
            LocalDateTime lockedAt,
            int students,

            // 0: the class teacher has not set the maximum marks yet
            int subjects,
            int marksEntered,
            int marksExpected
    ) {
    }
}
