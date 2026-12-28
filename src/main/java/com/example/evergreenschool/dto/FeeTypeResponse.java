package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.ChargeFrequency;
import com.example.evergreenschool.domain.FeeRecordStatus;

public record FeeTypeResponse(

        Long id,
        String feeName,
        ChargeFrequency chargeFrequency,
        FeeRecordStatus status

) {
}
