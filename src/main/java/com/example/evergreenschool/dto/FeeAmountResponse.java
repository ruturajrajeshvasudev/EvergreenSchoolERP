package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ChargeFrequency;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FeeAmountResponse(

        Long feeTypeId,
        String feeName,
        ChargeFrequency chargeFrequency,
        BigDecimal amount,
        LocalDate dueDate

) {
}
