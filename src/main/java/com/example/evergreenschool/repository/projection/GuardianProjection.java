package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.GuardianRelationship;

public interface GuardianProjection {

    Long getId();

    String getGuardianName();

    GuardianRelationship getRelationship();

    String getMobile();

    String getEmail();

    String getOccupation();

    Boolean getPrimaryContact();
}
