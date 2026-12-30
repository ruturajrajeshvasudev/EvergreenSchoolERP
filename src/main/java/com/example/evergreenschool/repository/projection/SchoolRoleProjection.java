package com.example.evergreenschool.repository.projection;

import java.time.LocalDateTime;

public interface SchoolRoleProjection {

    Long getId();

    Long getSchoolId();

    String getRoleName();

    String getStatus();

    Long getUserCount();

    Long getCreatedBy();

    LocalDateTime getCreatedAt();

    Long getModifiedBy();

    LocalDateTime getUpdatedAt();
}