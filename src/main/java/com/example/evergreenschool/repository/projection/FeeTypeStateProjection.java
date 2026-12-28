package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.ChargeFrequency;

public interface FeeTypeStateProjection {

    ChargeFrequency getChargeFrequency();

    Integer getInUse();
}
