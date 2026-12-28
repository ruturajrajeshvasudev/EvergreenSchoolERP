package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.PeriodType;

import java.time.LocalTime;

/**
 * One period or break. The period is null for a year without school timings.
 */
public interface TimetablePeriodProjection {

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    LocalTime getSchoolStartTime();

    LocalTime getSchoolEndTime();

    Long getPeriodId();

    PeriodType getPeriodType();

    String getPeriodName();

    LocalTime getStartTime();

    LocalTime getEndTime();
}
