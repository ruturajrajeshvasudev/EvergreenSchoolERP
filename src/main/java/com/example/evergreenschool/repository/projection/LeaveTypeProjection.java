package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.LeaveTypeStatus;

import java.math.BigDecimal;

public interface LeaveTypeProjection {

    Long getId();

    String getTypeName();

    BigDecimal getDaysPerYear();

    Boolean getNeedsHrApproval();

    Boolean getLongLeave();

    Boolean getPaid();

    LeaveTypeStatus getStatus();

    Integer getLeaveYearStartMonth();
}
