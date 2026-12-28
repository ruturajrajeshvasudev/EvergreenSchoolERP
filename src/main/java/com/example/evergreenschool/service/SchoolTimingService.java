package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.SchoolTimingRequest;
import com.example.evergreenschool.dto.SchoolTimingResponse;

public interface SchoolTimingService {

    SchoolTimingResponse getTiming(Long schoolId, Long yearId);

    void createTiming(Long schoolId, Long yearId, Long userId, SchoolTimingRequest request);

    void updateTiming(
            Long schoolId, Long yearId, Long userId,
            SchoolTimingRequest request, boolean removeLessons);
}
