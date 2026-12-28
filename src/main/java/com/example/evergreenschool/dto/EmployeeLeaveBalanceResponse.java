package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StaffType;

import java.util.List;

public record EmployeeLeaveBalanceResponse(

        Long userId,
        String employeeCode,
        String employeeName,
        String department,
        String designation,
        StaffType staffType,
        List<LeaveBalanceResponse> balances

) {
}
