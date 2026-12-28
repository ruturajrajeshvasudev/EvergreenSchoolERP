package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.ChargeFrequency;
import com.example.evergreenschool.domain.FeeRecordStatus;

public interface FeeTypeProjection {

    Long getId();

    String getFeeName();

    ChargeFrequency getChargeFrequency();

    FeeRecordStatus getStatus();
}
