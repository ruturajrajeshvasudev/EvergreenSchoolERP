package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AppliedLeaveResponse(

        Long id,
        Long userId,
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        boolean halfDay,
        BigDecimal days,
        LeaveStatus status

) {
}
