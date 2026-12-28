package com.example.evergreenschool.repository.projection;

import java.math.BigDecimal;

public interface LeaveUsageProjection {

    Long getUserId();

    Long getLeaveTypeId();

    BigDecimal getApprovedDays();

    BigDecimal getPendingDays();
}
