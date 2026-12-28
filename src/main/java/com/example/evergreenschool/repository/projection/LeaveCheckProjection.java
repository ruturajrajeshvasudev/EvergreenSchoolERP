package com.example.evergreenschool.repository.projection;

import java.math.BigDecimal;

public interface LeaveCheckProjection {

    String getTypeName();

    BigDecimal getDaysPerYear();

    Boolean getNeedsHrApproval();

    Boolean getLongLeave();

    BigDecimal getUsedDays();

    Integer getOverlapping();

    Integer getMarkedPresent();

    Integer getManagerActive();
}
