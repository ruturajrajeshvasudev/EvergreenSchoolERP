package com.example.evergreenschool.dto;

import java.time.LocalDate;
import java.util.List;

public record MyLeaveBalanceResponse(

        LocalDate leaveYearStart,
        LocalDate leaveYearEnd,
        List<LeaveBalanceResponse> balances

) {
}
