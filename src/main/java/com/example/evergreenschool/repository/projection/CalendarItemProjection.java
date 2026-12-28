package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.CalendarItemType;

import java.time.LocalDate;

public interface CalendarItemProjection {

    CalendarItemType getType();

    // Null for a holiday
    Long getEventId();

    String getHeading();

    String getDescription();

    LocalDate getStartDate();

    LocalDate getEndDate();
}
