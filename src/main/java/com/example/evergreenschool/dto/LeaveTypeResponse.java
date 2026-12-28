package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveTypeStatus;

import java.math.BigDecimal;

public record LeaveTypeResponse(

        Long id,
        String typeName,
        BigDecimal daysPerYear,
        boolean needsHrApproval,
        boolean longLeave,
        boolean paid,
        LeaveTypeStatus status

) {
}
