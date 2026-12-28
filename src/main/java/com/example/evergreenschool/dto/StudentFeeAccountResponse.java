package com.example.evergreenschool.dto;

import java.math.BigDecimal;
import java.util.List;

public record StudentFeeAccountResponse(

        Long studentId,
        String admissionNumber,
        String firstName,
        String middleName,
        String lastName,
        // Cancelled fees are not counted
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal dueAmount,
        // The part of dueAmount that is from earlier years
        BigDecimal previousDues,
        List<StudentFeeResponse> fees,
        List<FeePaymentResponse> payments

) {
}
