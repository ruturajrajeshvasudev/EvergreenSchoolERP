package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PaymentMode;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FeePaymentResponse(

        Long id,
        Long receiptNumber,
        Long studentFeeId,
        String feeName,
        String chargePeriod,
        // The year in which it was paid
        Long academicYearId,
        String yearName,
        BigDecimal amount,
        LocalDate paymentDate,
        PaymentMode paymentMode,
        String referenceNumber

) {
}
