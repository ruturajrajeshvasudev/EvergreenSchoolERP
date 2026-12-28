package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ExamResult;
import com.example.evergreenschool.domain.PromotionDecision;
import com.example.evergreenschool.domain.PromotionStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * One class with everything that the promotion screen needs.
 */
public record ClassPromotionResponse(

        ClassTeacherOfResponse classDetails,
        TeacherResponse classTeacher,

        // Null when the next year is not prepared yet
        NextYear nextYear,

        // Null when nothing was sent
        PromotionStatus status,
        LocalDateTime requestedAt,
        String requestedBy,
        LocalDateTime decidedAt,
        String decidedBy,
        String note,

        // The latest exam with locked marks. Null when there is none.
        Exam exam,

        // Exams of this class whose marks are not locked yet: show a warning
        int openExams,

        boolean canRequest,
        boolean canApprove,
        List<NextClass> nextClasses,
        List<Student> students

) {

    public record NextYear(Long academicYearId, String yearName) {
    }

    public record Exam(Long examId, String examName, LocalDate endDate) {
    }

    // students: who is in the new class already
    public record NextClass(
            Long classId,
            String className,
            String sectionName,
            int capacity,
            int students
    ) {
    }

    // decision is null when the management must decide. newClassId is the class in the new
    // year, once the student has one.
    public record Student(
            Long studentId,
            String admissionNumber,
            String rollNumber,
            String studentName,
            ExamResult examResult,
            BigDecimal percentage,
            PromotionDecision decision,
            Long nextClassId,
            Long newClassId
    ) {
    }
}
