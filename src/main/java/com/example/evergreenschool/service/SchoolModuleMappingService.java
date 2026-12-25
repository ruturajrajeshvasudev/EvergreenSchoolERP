package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.SchoolModuleResponse;

import java.util.List;

public interface SchoolModuleMappingService {

    List<SchoolModuleResponse> getSchoolModules(
            String schoolId
    );
}