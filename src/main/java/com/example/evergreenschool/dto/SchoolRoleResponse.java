package com.example.evergreenschool.dto;

public record SchoolRoleResponse(

        Long id,
        String schoolId,
        String roleName,
        String status
) {
}