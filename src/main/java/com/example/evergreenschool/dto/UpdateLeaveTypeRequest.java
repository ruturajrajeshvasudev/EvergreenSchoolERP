package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveTypeStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpdateLeaveTypeRequest(

        @NotBlank(message = "Please enter a leave type name.")
        @Size(max = 100, message = "Leave type name cannot exceed 100 characters.")
        String typeName,

        // Left out means no limit
        @DecimalMin(value = "0.5", message = "Days per year must be at least 0.5.")
        @DecimalMax(value = "366", message = "Days per year cannot exceed 366.")
        @Digits(integer = 3, fraction = 1, message = "Days per year can have one decimal.")
        BigDecimal daysPerYear,

        // HR approves after the manager, for example maternity
        @NotNull(message = "Please select whether HR must approve too.")
        Boolean needsHrApproval,

        // Weekly offs and holidays inside the leave are counted too
        @NotNull(message = "Please select whether this is a long leave.")
        Boolean longLeave,

        @NotNull(message = "Please select whether this leave is paid.")
        Boolean paid,

        @NotNull(message = "Please select a status.")
        LeaveTypeStatus status

) {
}
