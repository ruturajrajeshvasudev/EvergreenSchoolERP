package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.repository.SchoolModuleMappingRepository;
import com.example.evergreenschool.service.SchoolModuleMappingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SchoolModuleMappingServiceImpl
        implements SchoolModuleMappingService {

    private final SchoolModuleMappingRepository repository;

    @Override
    public List<SchoolModuleResponse> getSchoolModules(
            Long schoolId) {

        return repository.findActiveModulesBySchoolId(schoolId)
                .stream()
                .map(module -> new SchoolModuleResponse(
                        module.getId(),
                        module.getSchoolId(),
                        module.getModuleId(),
                        module.getModuleKey(),
                        module.getModuleName(),
                        module.getStatus()
                ))
                .toList();
    }
}
