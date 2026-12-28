package com.example.evergreenschool.repository.projection;

import com.example.evergreenschool.domain.UserStatus;

public interface UsernameOwnerProjection {

    Long getId();

    Long getSchoolId();

    UserStatus getStatus();
}
