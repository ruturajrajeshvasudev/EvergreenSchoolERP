package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.FeeRecordStatus;

public interface FeeStructureStateProjection {

    Long getAcademicYearId();

    Long getClassId();

    AcademicYearStatus getYearStatus();

    AcademicRecordStatus getClassStatus();

    FeeRecordStatus getStatus();
}
