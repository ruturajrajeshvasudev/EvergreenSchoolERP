package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.LeaveStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public interface LeaveRequestProjection {

    Long getId();

    Long getUserId();

    String getEmployeeCode();

    String getFirstName();

    String getLastName();

    Long getLeaveTypeId();

    String getLeaveType();

    LocalDate getStartDate();

    LocalDate getEndDate();

    Boolean getHalfDay();

    BigDecimal getDays();

    String getReason();

    Boolean getNeedsHrApproval();

    LeaveStatus getStatus();

    String getManagerName();

    String getDecidedByName();

    LocalDateTime getDecidedAt();

    String getDecisionNote();

    LocalDateTime getCreatedAt();
}
