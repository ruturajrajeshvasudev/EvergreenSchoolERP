package com.example.evergreenschool.dto;

public record SchoolRoleResponse(

        Long id,
        Long schoolId,
        String roleName,
        String status,
        // Super Admin: every school has it, and it cannot be changed
        boolean fixedRole,
        // People who have the role, also blocked ones. Above 0 it cannot be made inactive.
        long userCount
) {
}