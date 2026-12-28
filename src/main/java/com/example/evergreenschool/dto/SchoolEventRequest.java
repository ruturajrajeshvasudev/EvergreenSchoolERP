package com.example.evergreenschool.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SchoolEventRequest(

        @NotBlank(message = "Please enter a heading.")
        @Size(max = 150, message = "Heading cannot exceed 150 characters.")
        String heading,

        @Size(max = 500, message = "Description cannot exceed 500 characters.")
        String description,

        @NotNull(message = "Please select a date.")
        LocalDate startDate,

        // Left out means one day
        LocalDate endDate

) {

    // The calendar query relies on this limit
    public static final int MAX_DAYS_AFTER_START = 100;

    public LocalDate lastDate() {
        return endDate == null ? startDate : endDate;
    }

    @AssertTrue(message = "The end date must be on or after the start date, at most 100 days later.")
    public boolean isValidPeriod() {
        return startDate == null
                || (!lastDate().isBefore(startDate)
                && !lastDate().isAfter(startDate.plusDays(MAX_DAYS_AFTER_START)));
    }
}
