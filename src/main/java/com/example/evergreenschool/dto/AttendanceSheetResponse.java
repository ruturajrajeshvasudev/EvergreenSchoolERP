package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AttendanceDayStatus;
import com.example.evergreenschool.domain.StaffType;

import java.time.LocalDate;
import java.util.List;

/**
 * All employees of one day. On a weekly off or a holiday, dayOff has its name
 * and nobody can be marked.
 */
public record AttendanceSheetResponse(

        LocalDate date,
        String dayOff,
        List<Employee> employees

) {

    // With a half-day leave, leaveType is filled and the status is the other half
    public record Employee(

            Long userId,
            String employeeCode,
            String employeeName,
            String department,
            String designation,
            StaffType staffType,
            AttendanceDayStatus status,
            String leaveType,
            boolean halfDayLeave

    ) {
    }
}
