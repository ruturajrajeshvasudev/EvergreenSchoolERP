package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.AcademicYearStatus;

// The class is null if it is not in the academic year

public interface PlacementStateProjection {

    AcademicYearStatus getYearStatus();

    AcademicRecordStatus getClassStatus();
}
