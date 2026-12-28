package com.example.evergreenschool.repository.projection;

public interface ManagerCheckProjection {

    // 1 if the manager is an active user of the school
    Integer getValid();

    // 1 if the manager reports, directly or not, to the user
    Integer getCircular();
}
