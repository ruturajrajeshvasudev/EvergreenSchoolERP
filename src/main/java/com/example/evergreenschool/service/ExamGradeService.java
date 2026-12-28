package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.GradesResponse;
import com.example.evergreenschool.dto.SetGradesRequest;

public interface ExamGradeService {

    GradesResponse getGrades(Long schoolId, Long yearId);

    void setGrades(
            Long schoolId, Long yearId, Long userId,
            SetGradesRequest request, boolean changeLockedResults);
}
