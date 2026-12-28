package com.example.evergreenschool.dto;

import java.math.BigDecimal;

/**
 * The balance of one leave type. Without a yearly limit, daysPerYear and
 * availableDays are null.
 */
public record LeaveBalanceResponse(

        Long leaveTypeId,
        String leaveType,
        boolean longLeave,
        boolean paid,
        BigDecimal daysPerYear,
        BigDecimal approvedDays,
        BigDecimal pendingDays,
        BigDecimal availableDays

) {
}
