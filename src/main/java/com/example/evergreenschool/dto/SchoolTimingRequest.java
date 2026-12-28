package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PeriodType;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;

/**
 * The whole school day: when it starts and ends, and every period and break in it.
 */
public record SchoolTimingRequest(

        @NotNull(message = "Please enter when the school starts.")
        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @NotNull(message = "Please enter when the school ends.")
        @JsonFormat(pattern = "HH:mm")
        LocalTime endTime,

        @NotEmpty(message = "Please add the periods and breaks.")
        @Size(max = 30, message = "A school day cannot have more than 30 periods and breaks.")
        List<@NotNull(message = "Please enter the period.") @Valid Period> periods

) {

    public record Period(

            // From GET. Left out for a new one.
            @Positive(message = "Invalid period ID.")
            Long id,

            @NotNull(message = "Please select PERIOD or BREAK.")
            PeriodType type,

            @NotBlank(message = "Please enter a name.")
            @Size(max = 50, message = "Name cannot exceed 50 characters.")
            String name,

            @NotNull(message = "Please enter the start time.")
            @JsonFormat(pattern = "HH:mm")
            LocalTime startTime,

            @NotNull(message = "Please enter the end time.")
            @JsonFormat(pattern = "HH:mm")
            LocalTime endTime
    ) {
    }
}
