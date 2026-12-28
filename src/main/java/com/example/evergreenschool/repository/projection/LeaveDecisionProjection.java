package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.LeaveStatus;

import java.time.LocalDate;

public interface LeaveDecisionProjection {

    Long getUserId();

    Long getSchoolId();

    LocalDate getStartDate();

    LeaveStatus getStatus();

    Boolean getNeedsHrApproval();

    Long getActiveManagerId();

    Integer getMarkedPresent();
}
