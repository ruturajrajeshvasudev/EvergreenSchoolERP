package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StaffType;

public record MonthlyAttendanceResponse(

        Long userId,
        String employeeCode,
        String employeeName,
        String department,
        String designation,
        StaffType staffType,
        AttendanceTotals totals

) {
}
