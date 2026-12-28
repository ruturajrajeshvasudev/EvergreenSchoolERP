package com.example.evergreenschool.dto;

import java.math.BigDecimal;

public record CreateFeePaymentResponse(

        Long receiptNumber,
        BigDecimal amount,
        String message

) {
}
