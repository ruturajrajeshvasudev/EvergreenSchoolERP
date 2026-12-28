package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PaymentMode;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FeeReceiptResponse(

        Long receiptNumber,
        Long studentId,
        String admissionNumber,
        String firstName,
        String middleName,
        String lastName,
        BigDecimal amount,
        // "Maintenance fee, Tuition fee"
        String feeNames,
        LocalDate paymentDate,
        PaymentMode paymentMode,
        String referenceNumber

) {
}
