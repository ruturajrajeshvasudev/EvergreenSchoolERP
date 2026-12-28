package com.example.evergreenschool.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Set;

public record SubmitClassAttendanceRequest(

        @NotNull(message = "Please select a date.")
        LocalDate date,

        @NotNull(message = "The list of present students is required. It can be empty.")
        @Size(max = 1000, message = "At most 1000 students can be saved at once.")
        Set<@NotNull(message = "Invalid student ID.")
        @Positive(message = "Invalid student ID.") Long> presentStudentIds,

        @NotNull(message = "The list of absent students is required. It can be empty.")
        @Size(max = 1000, message = "At most 1000 students can be saved at once.")
        Set<@NotNull(message = "Invalid student ID.")
        @Positive(message = "Invalid student ID.") Long> absentStudentIds

) {

    @AssertTrue(message = "A student cannot be both present and absent.")
    public boolean isEveryStudentOnce() {
        return presentStudentIds == null || absentStudentIds == null
                || Collections.disjoint(presentStudentIds, absentStudentIds);
    }
}
