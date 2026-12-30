package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.dto.UpdateSchoolModulesRequest;
import com.example.evergreenschool.security.AuthenticatedUser;

import java.util.List;

public interface SchoolModuleMappingService {

    List<SchoolModuleResponse> getSchoolModules(
            Long schoolId
    );

    void updateSchoolModules(
            AuthenticatedUser user,
            Long schoolId,
            UpdateSchoolModulesRequest request
    );
}