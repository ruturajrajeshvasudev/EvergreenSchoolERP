package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.ChargeFrequency;
import com.example.evergreenschool.domain.FeeRecordStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface FeeStructureProjection {

    Long getClassId();

    String getClassName();

    String getSectionName();

    Long getStructureId();

    String getStructureName();

    FeeRecordStatus getStatus();

    Long getFeeTypeId();

    String getFeeName();

    ChargeFrequency getChargeFrequency();

    BigDecimal getAmount();

    LocalDate getDueDate();
}
