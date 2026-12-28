package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamClassStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The students of a class with their marks in one subject.
 */
public record ExamMarksResponse(

        Long examId,
        String examName,
        ClassTeacherOfResponse classDetails,
        ExamClassStatus status,
        boolean canEnterMarks,
        Subject subject,
        List<Student> students

) {

    public record Subject(

            Long subjectId,
            String subjectName,
            String subjectCode,
            TeacherResponse teacher,
            BigDecimal theoryMaxMarks,
            BigDecimal theoryPassingMarks,
            BigDecimal practicalMaxMarks,
            BigDecimal practicalPassingMarks
    ) {
    }

    public record Student(

            Long studentId,
            String rollNumber,
            String studentName,
            BigDecimal theory,
            boolean theoryAbsent,
            BigDecimal practical,
            boolean practicalAbsent,
            boolean notApplicable,

            // False: something is still missing, so the class cannot be locked
            boolean complete,

            // Who saved it last. Null if nothing was entered yet.
            String savedBy,
            LocalDateTime savedAt
    ) {
    }
}
