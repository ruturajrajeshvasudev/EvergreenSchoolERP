package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.UserStatus;

import java.time.LocalDateTime;

/**
 * The part of a user that login, token refresh and /me need.
 */
public interface UserAccountProjection {

    Long getId();

    Long getSchoolId();

    String getFirstName();

    String getLastName();

    String getUsername();

    String getEmail();

    String getMobile();

    String getPasswordHash();

    UserStatus getStatus();

    LocalDateTime getLastLogin();

    Long getCreatedBy();

    Long getModifiedBy();

    LocalDateTime getCreatedAt();

    LocalDateTime getUpdatedAt();

    Long getSessionVersion();

    LocalDateTime getSessionExpiresAt();
}
