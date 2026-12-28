package com.example.evergreenschool.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.util.Set;

public record HrmsSettingsRequest(

        // An empty list means no weekly off
        @NotNull(message = "Please select the weekly offs.")
        @Size(max = 6, message = "At least one day of the week must be a working day.")
        Set<@NotNull(message = "Invalid day.") DayOfWeek> weeklyOffs,

        @NotNull(message = "Please select the month in which the leave year starts.")
        @Min(value = 1, message = "Month must be between 1 and 12.")
        @Max(value = 12, message = "Month must be between 1 and 12.")
        Integer leaveYearStartMonth

) {
}
