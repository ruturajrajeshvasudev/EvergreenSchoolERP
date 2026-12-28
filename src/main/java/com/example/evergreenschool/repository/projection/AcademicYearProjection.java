package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;

import java.time.LocalDate;

public interface AcademicYearProjection {

    Long getId();

    String getYearName();

    String getYearLabel();

    LocalDate getStartDate();

    LocalDate getEndDate();

    AcademicYearStatus getStatus();
}
