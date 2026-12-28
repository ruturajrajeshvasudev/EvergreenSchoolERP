package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PromotionStatus;

import java.time.LocalDateTime;

/**
 * One class in the list of the Super Admin.
 */
public record PromotionSummaryResponse(

        Long classId,
        String className,
        String sectionName,
        TeacherResponse classTeacher,

        // Null when nothing was sent
        PromotionStatus status,
        LocalDateTime requestedAt,
        LocalDateTime decidedAt,

        // Active students of the class, and how many of them have a class in the next year
        int students,
        int alreadyInNewYear

) {
}
