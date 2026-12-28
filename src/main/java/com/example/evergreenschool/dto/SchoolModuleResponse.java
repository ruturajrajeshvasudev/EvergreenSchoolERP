package com.example.evergreenschool.dto;

public record SchoolModuleResponse(
        Long id,
        Long schoolId,
        Long moduleId,
        String moduleKey,
        String moduleName,
        String status
) {
}