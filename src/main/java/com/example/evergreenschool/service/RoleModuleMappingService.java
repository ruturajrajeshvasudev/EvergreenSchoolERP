package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;

import java.util.List;

public interface RoleModuleMappingService {

    List<RoleModuleResponse> getRoleModules(
            String schoolId,
            Long roleId
    );

    void updateRoleModules(
            String schoolId,
            Long userId,
            Long roleId,
            UpdateRoleModulesRequest request
    );
}