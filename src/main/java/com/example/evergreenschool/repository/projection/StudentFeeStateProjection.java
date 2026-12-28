package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.StudentFeeStatus;

import java.math.BigDecimal;

public interface StudentFeeStateProjection {

    BigDecimal getStructureAmount();

    BigDecimal getAmount();

    BigDecimal getPaidAmount();

    StudentFeeStatus getStatus();
}
