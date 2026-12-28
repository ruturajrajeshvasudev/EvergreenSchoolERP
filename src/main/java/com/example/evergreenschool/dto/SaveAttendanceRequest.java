package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.AttendanceMark;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record SaveAttendanceRequest(

        @NotNull(message = "Please select a date.")
        LocalDate date,

        @NotEmpty(message = "Please mark at least one employee.")
        @Size(max = 1000, message = "At most 1000 employees can be saved at once.")
        List<@NotNull(message = "Invalid entry.") @Valid Entry> entries

) {

    public record Entry(

            @NotNull(message = "Employee ID is required.")
            @Positive(message = "Invalid employee ID.")
            Long userId,

            @NotNull(message = "Please select present, absent or half day.")
            AttendanceMark status

    ) {
    }

    @AssertTrue(message = "An employee can be listed only once.")
    public boolean isEveryEmployeeOnce() {
        return entries == null || entries.contains(null)
                || entries.stream().map(Entry::userId).distinct().count() == entries.size();
    }
}
