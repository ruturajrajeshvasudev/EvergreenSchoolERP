package com.example.evergreenschool.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalTime;
import java.util.List;

public record SchoolTimingResponse(

        Long academicYearId,
        String yearName,

        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @JsonFormat(pattern = "HH:mm")
        LocalTime endTime,

        // Without the breaks
        int numberOfPeriods,

        // In the order of the day, with the breaks
        List<TimetablePeriodResponse> periods

) {
}
