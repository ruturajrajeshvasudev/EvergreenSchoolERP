package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;
import com.example.evergreenschool.security.AuthenticatedUser;

import java.util.List;

public interface RoleModuleMappingService {

    Long getSchoolIdOfRole(Long roleId);

    List<RoleModuleResponse> getRoleModules(
            Long schoolId,
            Long roleId
    );

    void updateRoleModules(
            AuthenticatedUser user,
            Long roleId,
            UpdateRoleModulesRequest request
    );
}