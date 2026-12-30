package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.dto.UpdateSchoolModulesRequest;
import com.example.evergreenschool.exception.ResourceNotFoundException;
import com.example.evergreenschool.repository.SchoolModuleMappingRepository;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.SchoolModuleMappingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolModuleMappingServiceImpl
        implements SchoolModuleMappingService {

    private final SchoolModuleMappingRepository repository;
    private final SchoolRepository schoolRepository;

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


    // UPDATE SCHOOL MODULES

    // READ_COMMITTED for the same reason as in RoleModuleMappingServiceImpl
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateSchoolModules(
            AuthenticatedUser user,
            Long schoolId,
            UpdateSchoolModulesRequest request) {

        Set<Long> moduleIds = request.moduleIds();

        // Two changes for the same school wait for one another
        schoolRepository.lockSchool(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "School not found with id: " + schoolId));

        // Empty selection means that the school has no module any more
        if (moduleIds.isEmpty()) {
            repository.deactivateAllModules(schoolId);
        } else {
            if (repository.countActiveModules(moduleIds) != moduleIds.size()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "One or more selected modules do not exist. "
                                + "Please refresh the module list and try again."
                );
            }

            repository.deactivateRemovedModules(schoolId, moduleIds);
            repository.activateModules(schoolId, moduleIds);
        }

        log.info("School modules updated. schoolId={}, modules={}, by={}",
                schoolId, moduleIds, user.userId());
    }
}
