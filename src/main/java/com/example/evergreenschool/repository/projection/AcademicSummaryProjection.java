package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;

public interface AcademicSummaryProjection {

    Long getAcademicYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    Long getClassCount();

    Long getSectionCount();

    Long getSubjectCount();
}
