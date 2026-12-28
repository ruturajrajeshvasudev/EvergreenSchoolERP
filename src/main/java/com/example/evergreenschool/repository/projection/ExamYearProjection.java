package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;

import java.time.LocalDate;

/**
 * An academic year, to check it before something is saved in it.
 */
public interface ExamYearProjection {

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    LocalDate getYearStart();

    LocalDate getYearEnd();
}
