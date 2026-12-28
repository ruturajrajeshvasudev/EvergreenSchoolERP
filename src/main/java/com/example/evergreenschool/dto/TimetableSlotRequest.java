package com.example.evergreenschool.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;

public record TimetableSlotRequest(

        // The subject also says who teaches it
        @NotNull(message = "Please select a subject.")
        @Positive(message = "Invalid subject ID.")
        Long subjectId,

        @NotNull(message = "Please select a day.")
        DayOfWeek day,

        @NotNull(message = "Please select a period.")
        @Positive(message = "Invalid period ID.")
        Long periodId,

        // Left out: the room of the class
        @Size(max = 50, message = "Room cannot exceed 50 characters.")
        String room

) {
}
