package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;

public interface FeeClassStateProjection {

    Long getAcademicYearId();

    AcademicYearStatus getYearStatus();

    AcademicRecordStatus getClassStatus();
}
