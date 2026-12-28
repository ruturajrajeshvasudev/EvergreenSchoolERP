package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * One lesson, or a whole week at once.
 */
public record AddTimetableSlotsRequest(

        // 7 days with 30 periods
        @NotEmpty(message = "Please add at least one lesson.")
        @Size(max = 210, message = "A week cannot have more than 210 lessons.")
        List<@NotNull(message = "Please enter the lesson.") @Valid TimetableSlotRequest> slots

) {
}
