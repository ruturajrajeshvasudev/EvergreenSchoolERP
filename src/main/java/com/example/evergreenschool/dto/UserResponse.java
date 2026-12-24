package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.entity.User;

import java.time.LocalDateTime;

public record UserResponse(

        Long id,
        String schoolId,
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

    public static UserResponse from(User user) {

        return new UserResponse(
                user.getId(),
                user.getSchoolId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getStatus(),
                user.getLastLogin(),
                user.getCreatedBy(),
                user.getModifiedBy(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}