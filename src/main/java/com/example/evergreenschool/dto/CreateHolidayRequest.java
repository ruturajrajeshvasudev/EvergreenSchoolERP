package com.example.evergreenschool.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateHolidayRequest(

        @NotBlank(message = "Please enter a holiday name.")
        @Size(max = 100, message = "Holiday name cannot exceed 100 characters.")
        String holidayName,

        @NotNull(message = "Please select a date.")
        LocalDate startDate,

        // Left out means one day
        LocalDate endDate

) {

    public LocalDate lastDate() {
        return endDate == null ? startDate : endDate;
    }

    @AssertTrue(message = "The end date must be on or after the start date, at most 100 days later.")
    public boolean isValidPeriod() {
        return startDate == null
                || (!lastDate().isBefore(startDate) && !lastDate().isAfter(startDate.plusDays(100)));
    }
}
