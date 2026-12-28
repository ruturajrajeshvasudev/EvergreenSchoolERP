package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;

import java.math.BigDecimal;

/**
 * The year on every row, with one row per grade. A year without grades has one row with a
 * null gradeName.
 */
public interface GradeRangeProjection {

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    String getGradeName();

    BigDecimal getMinPercentage();
}
