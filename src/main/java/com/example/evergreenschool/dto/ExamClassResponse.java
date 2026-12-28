package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamClassStatus;
import com.example.evergreenschool.domain.ExamStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One class in one exam, with its subjects. A subject teacher gets only their own subjects.
 */
public record ExamClassResponse(

        Long examId,
        String examName,
        LocalDate startDate,
        LocalDate endDate,
        ExamStatus examStatus,
        ClassTeacherOfResponse classDetails,
        TeacherResponse classTeacher,
        ExamClassStatus status,
        LocalDateTime lockedAt,
        LocalDateTime reopenedAt,

        // What the logged-in user may do now, so that the UI knows which buttons to show
        boolean canSetSubjects,
        boolean canLock,

        List<Subject> subjects

) {

    public record Subject(

            Long subjectId,
            String subjectName,
            String subjectCode,
            TeacherResponse teacher,

            // False: the class teacher has not added this subject to the exam. Then all
            // marks are null.
            boolean inExam,
            BigDecimal theoryMaxMarks,
            BigDecimal theoryPassingMarks,
            BigDecimal practicalMaxMarks,
            BigDecimal practicalPassingMarks,
            int students,

            // Students with complete marks
            int entered,
            boolean canEnterMarks
    ) {
    }
}
