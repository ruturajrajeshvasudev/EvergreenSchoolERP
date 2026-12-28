package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.PaymentMode;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface FeeReceiptProjection {

    Long getReceiptNumber();

    Long getStudentId();

    String getAdmissionNumber();

    String getFirstName();

    String getMiddleName();

    String getLastName();

    BigDecimal getAmount();

    String getFeeNames();

    LocalDate getPaymentDate();

    PaymentMode getPaymentMode();

    String getReferenceNumber();
}
