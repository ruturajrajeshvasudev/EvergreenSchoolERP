package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicYearStatus;

public interface AcademicOptionProjection {

    Long getYearId();

    String getYearName();

    AcademicYearStatus getYearStatus();

    Integer getSelected();

    Long getClassId();

    String getClassName();

    String getSectionName();
}
