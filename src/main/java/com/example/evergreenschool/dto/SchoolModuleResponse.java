package com.example.evergreenschool.dto;

public record SchoolModuleResponse(
        Long id,
        String schoolId,
        Long moduleId,
        String moduleKey,
        String moduleName,
        String status
) {
}