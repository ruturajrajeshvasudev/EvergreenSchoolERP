package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PeriodType;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalTime;

public record TimetablePeriodResponse(

        Long id,
        PeriodType type,
        String name,

        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @JsonFormat(pattern = "HH:mm")
        LocalTime endTime

) {
}
