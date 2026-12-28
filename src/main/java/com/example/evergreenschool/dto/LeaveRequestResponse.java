package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveStatus;
import com.example.evergreenschool.repository.projection.LeaveRequestProjection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record LeaveRequestResponse(

        Long id,
        Long userId,
        String employeeCode,
        String employeeName,
        Long leaveTypeId,
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        boolean halfDay,
        BigDecimal days,
        String reason,
        boolean needsHrApproval,
        LeaveStatus status,
        String managerName,
        String decidedByName,
        LocalDateTime decidedAt,
        String decisionNote,
        LocalDateTime appliedAt

) {

    public static LeaveRequestResponse from(LeaveRequestProjection leave) {

        return new LeaveRequestResponse(
                leave.getId(),
                leave.getUserId(),
                leave.getEmployeeCode(),
                leave.getFirstName() + " " + leave.getLastName(),
                leave.getLeaveTypeId(),
                leave.getLeaveType(),
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getHalfDay(),
                leave.getDays(),
                leave.getReason(),
                leave.getNeedsHrApproval(),
                leave.getStatus(),
                leave.getManagerName(),
                leave.getDecidedByName(),
                leave.getDecidedAt(),
                leave.getDecisionNote(),
                leave.getCreatedAt()
        );
    }
}
