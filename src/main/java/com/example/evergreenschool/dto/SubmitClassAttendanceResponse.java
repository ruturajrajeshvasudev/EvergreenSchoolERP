package com.example.evergreenschool.dto;

import java.time.LocalDate;

public record SubmitClassAttendanceResponse(

        String message,
        Long classId,
        LocalDate date,
        int presentCount,
        int absentCount

) {
}
