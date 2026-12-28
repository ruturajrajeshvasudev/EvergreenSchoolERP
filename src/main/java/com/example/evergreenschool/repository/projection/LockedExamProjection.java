package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.ExamStatus;

import java.time.LocalDate;

/**
 * An exam whose row is locked until the end of the transaction.
 */
public interface LockedExamProjection {

    Long getAcademicYearId();

    ExamStatus getExamStatus();

    AcademicYearStatus getYearStatus();

    LocalDate getYearStart();

    LocalDate getYearEnd();
}
