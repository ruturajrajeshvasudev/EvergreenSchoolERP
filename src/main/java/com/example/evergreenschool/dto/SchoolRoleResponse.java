package com.example.evergreenschool.dto;

public record SchoolRoleResponse(

        Long id,
        Long schoolId,
        String roleName,
        String status
) {
}