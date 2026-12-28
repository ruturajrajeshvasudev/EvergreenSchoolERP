package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.domain.Gender;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The result of one student. The percentage and grade are null if no subject applies to them.
 */
public record StudentResultResponse(

        Long studentId,
        String admissionNumber,
        String rollNumber,
        String studentName,
        Gender gender,
        LocalDate dateOfBirth,
        String guardianName,
        List<Subject> subjects,
        BigDecimal totalMarks,
        BigDecimal totalMaxMarks,
        BigDecimal percentage,
        String grade,
        ExamResult result

) {

    public record Subject(

            Long subjectId,
            String subjectName,
            String subjectCode,

            // Null if the subject has no such part
            Part theory,
            Part practical,

            // Theory and practical together. Null if the subject does not apply.
            BigDecimal marks,
            BigDecimal maxMarks,
            BigDecimal percentage,
            String grade,
            ExamResult result
    ) {
    }

    // Marks are null if the student was absent, or the subject does not apply
    public record Part(

            BigDecimal marks,
            boolean absent,
            BigDecimal maxMarks,
            BigDecimal passingMarks
    ) {
    }
}
