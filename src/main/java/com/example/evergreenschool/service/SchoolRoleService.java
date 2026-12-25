package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;

import java.util.List;

public interface SchoolRoleService {

    void createRole(
            String schoolId,
            Long userId,
            CreateSchoolRoleRequest request
    );

    List<SchoolRoleResponse> getAllRoles(
            String schoolId
    );

    SchoolRoleResponse getRoleById(
            String schoolId,
            Long roleId
    );

    void updateRole(
            String schoolId,
            Long userId,
            Long roleId,
            UpdateSchoolRoleRequest request
    );
}