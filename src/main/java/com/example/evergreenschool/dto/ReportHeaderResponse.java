package com.example.evergreenschool.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * What is the same on every report card of a class.
 */
public record ReportHeaderResponse(

        School school,
        Long examId,
        String examName,
        LocalDate startDate,
        LocalDate endDate,
        ClassTeacherOfResponse classDetails,
        TeacherResponse classTeacher,
        LocalDateTime lockedAt,

        // The highest first. Empty if the school has set none.
        List<GradeRangeDto> grades

) {

    public record School(

            String schoolName,
            String board,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pincode,
            String contactNumber
    ) {
    }
}
