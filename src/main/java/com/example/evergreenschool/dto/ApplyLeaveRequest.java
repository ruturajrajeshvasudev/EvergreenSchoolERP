package com.example.evergreenschool.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ApplyLeaveRequest(

        // Used only when HR applies for an employee. Otherwise it is ignored.
        @Positive(message = "Invalid employee ID.")
        Long userId,

        @NotNull(message = "Please select a leave type.")
        @Positive(message = "Invalid leave type ID.")
        Long leaveTypeId,

        @NotNull(message = "Please select a start date.")
        LocalDate startDate,

        @NotNull(message = "Please select an end date.")
        LocalDate endDate,

        // Left out means a full day
        Boolean halfDay,

        @NotBlank(message = "Please enter a reason.")
        @Size(max = 500, message = "Reason cannot exceed 500 characters.")
        String reason

) {

    public boolean isForHalfDay() {
        return Boolean.TRUE.equals(halfDay);
    }

    @AssertTrue(message = "The end date must be on or after the start date, within one year.")
    public boolean isValidPeriod() {
        return startDate == null || endDate == null
                || (!endDate.isBefore(startDate) && endDate.isBefore(startDate.plusYears(1)));
    }

    @AssertTrue(message = "A half day must start and end on the same date.")
    public boolean isValidHalfDay() {
        return !isForHalfDay() || startDate == null || startDate.equals(endDate);
    }
}
