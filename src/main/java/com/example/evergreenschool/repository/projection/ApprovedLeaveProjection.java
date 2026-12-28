package com.example.evergreenschool.repository.projection;

import java.time.LocalDate;

public interface ApprovedLeaveProjection {

    Long getUserId();

    String getLeaveType();

    LocalDate getStartDate();

    LocalDate getEndDate();

    Boolean getHalfDay();
}
