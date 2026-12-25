package com.example.evergreenschool.dto;

public record RoleModuleResponse(

        Long schoolModuleMappingId,
        Long moduleId,
        String moduleKey,
        String moduleName

) {
}