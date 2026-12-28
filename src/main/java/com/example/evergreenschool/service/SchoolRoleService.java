package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;
import com.example.evergreenschool.security.AuthenticatedUser;

import java.util.List;

public interface SchoolRoleService {

    void createRole(
            Long schoolId,
            AuthenticatedUser actor,
            CreateSchoolRoleRequest request
    );

    List<SchoolRoleResponse> getAllRoles(
            Long schoolId
    );

    SchoolRoleResponse getRoleById(
            Long schoolId,
            Long roleId
    );

    void updateRole(
            Long schoolId,
            Long userId,
            Long roleId,
            UpdateSchoolRoleRequest request
    );
}