package com.example.evergreenschool.repository.projection;

public interface AssignableRoleProjection {

    Long getId();

    String getRoleName();

    String getStatus();

    // Not null if the user already holds the role
    Long getMappingId();
}
