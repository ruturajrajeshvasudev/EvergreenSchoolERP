package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.PeriodType;

/**
 * A period that is locked while the timetable of its year changes.
 */
public interface LockedPeriodProjection {

    Long getClassId();

    Long getPeriodId();

    PeriodType getPeriodType();
}
