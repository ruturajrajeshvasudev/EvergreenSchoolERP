package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.PaymentMode;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface FeePaymentProjection {

    Long getId();

    Long getReceiptNumber();

    Long getStudentFeeId();

    String getFeeName();

    String getChargePeriod();

    Long getAcademicYearId();

    String getYearName();

    BigDecimal getAmount();

    LocalDate getPaymentDate();

    PaymentMode getPaymentMode();

    String getReferenceNumber();
}
