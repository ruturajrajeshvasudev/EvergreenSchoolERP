package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PaymentMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record CreateFeePaymentRequest(

        @NotNull(message = "Please select a student.")
        @Positive(message = "Invalid student ID.")
        Long studentId,

        @NotNull(message = "Please select the payment date.")
        @PastOrPresent(message = "The payment date cannot be in the future.")
        LocalDate paymentDate,

        @NotNull(message = "Please select a payment mode.")
        PaymentMode paymentMode,

        @Size(max = 100, message = "Reference number cannot exceed 100 characters.")
        String referenceNumber,

        @NotEmpty(message = "Please add at least one fee.")
        @Size(max = 50, message = "A payment can cover at most 50 fees.")
        List<@NotNull(message = "Payment details are required.") @Valid FeePaymentItemRequest> items

) {
}
