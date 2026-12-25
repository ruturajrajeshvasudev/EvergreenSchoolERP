package com.example.evergreenschool.repository.projection;

import java.time.LocalDateTime;

public interface SchoolRoleProjection {

    Long getId();

    String getSchoolId();

    String getRoleName();

    String getStatus();

    Long getCreatedBy();

    LocalDateTime getCreatedAt();

    Long getModifiedBy();

    LocalDateTime getUpdatedAt();
}