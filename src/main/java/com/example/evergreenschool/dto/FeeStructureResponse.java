package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.FeeRecordStatus;

import java.math.BigDecimal;
import java.util.List;

public record FeeStructureResponse(

        Long id,
        String structureName,
        FeeRecordStatus status,
        BigDecimal totalAmount,
        List<FeeAmountResponse> fees

) {
}
