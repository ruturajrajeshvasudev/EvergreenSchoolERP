package com.example.evergreenschool.dto;

import java.math.BigDecimal;

/**
 * Totals of a month up to today. The last four always add up to workingDays.
 */
public record AttendanceTotals(

        int workingDays,
        BigDecimal presentDays,
        BigDecimal absentDays,
        BigDecimal leaveDays,
        BigDecimal notMarkedDays

) {
}
