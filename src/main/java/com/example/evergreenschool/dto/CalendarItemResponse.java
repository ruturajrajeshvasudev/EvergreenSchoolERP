package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.CalendarItemType;

import java.time.LocalDate;

public record CalendarItemResponse(

        CalendarItemType type,

        // Only for an event. Holidays are changed by HR with the HRMS APIs.
        Long eventId,

        String heading,
        String description,
        LocalDate startDate,
        LocalDate endDate

) {
}
