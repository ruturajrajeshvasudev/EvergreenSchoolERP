package com.example.evergreenschool.dto;

public record ModuleResponse(
        Long id,
        String moduleKey,
        String moduleName,
        String status,
        String description,
        boolean alwaysIncluded
) {
}