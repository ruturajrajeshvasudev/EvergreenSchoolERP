package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.repository.SchoolModuleMappingRepository;
import com.example.evergreenschool.service.SchoolModuleMappingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolModuleMappingServiceImpl
        implements SchoolModuleMappingService {

    private final SchoolModuleMappingRepository repository;

    @Override
    @Transactional(readOnly = true)
    public List<SchoolModuleResponse> getSchoolModules(
            String schoolId) {

        log.debug("Fetching active modules for schoolId={}",
                schoolId);

        try {

            List<SchoolModuleResponse> modules =
                    repository.findActiveModulesBySchoolId(schoolId)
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

            log.debug(
                    "Fetched {} active modules for schoolId={}",
                    modules.size(),
                    schoolId
            );

            return modules;

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to fetch modules for schoolId={}",
                    schoolId,
                    exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to fetch school modules at the moment. "
                            + "Please try again later."
            );
        }
    }
}