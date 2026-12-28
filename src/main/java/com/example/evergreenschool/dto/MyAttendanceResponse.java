package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AttendanceDayStatus;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public record MyAttendanceResponse(

        YearMonth month,
        AttendanceTotals totals,
        List<Day> days

) {

    // The note is the name of the holiday or leave
    public record Day(LocalDate date, AttendanceDayStatus status, String note, boolean halfDayLeave) {
    }
}
