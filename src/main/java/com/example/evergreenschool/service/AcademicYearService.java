package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.AcademicOptionsResponse;
import com.example.evergreenschool.dto.AcademicSummaryResponse;
import com.example.evergreenschool.dto.AcademicYearResponse;

import java.util.List;

public interface AcademicYearService {

    List<AcademicYearResponse> getYears(Long schoolId);

    // No yearId means the current year

    AcademicSummaryResponse getSummary(Long schoolId, Long yearId);

    AcademicOptionsResponse getOptions(Long schoolId, Long yearId);
}
