package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.repository.projection.UserAccountProjection;

import java.time.LocalDateTime;

public record UserResponse(

        Long id,
        Long schoolId,
        String firstName,
        String lastName,
        String username,
        String email,
        String mobile,
        UserStatus status,
        LocalDateTime lastLogin,
        Long createdBy,
        Long modifiedBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt

) {

    public static UserResponse from(UserAccountProjection user) {

        return from(user, user.getLastLogin());
    }

    public static UserResponse from(
            UserAccountProjection user, LocalDateTime lastLogin) {

        return new UserResponse(
                user.getId(),
                user.getSchoolId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getStatus(),
                lastLogin,
                user.getCreatedBy(),
                user.getModifiedBy(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}