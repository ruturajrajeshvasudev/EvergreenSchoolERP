package com.example.evergreenschool.repository.projection;

public interface AuthenticatedUserProjection {
    Long getUserId();

    String getUsername();

    String getSchoolId();
}