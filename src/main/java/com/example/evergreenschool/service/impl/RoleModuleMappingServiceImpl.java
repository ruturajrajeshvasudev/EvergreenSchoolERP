package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;
import com.example.evergreenschool.repository.RoleModuleMappingRepository;
import com.example.evergreenschool.repository.SchoolRoleRepository;
import com.example.evergreenschool.service.RoleModuleMappingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleModuleMappingServiceImpl
        implements RoleModuleMappingService {

    private final RoleModuleMappingRepository repository;
    private final SchoolRoleRepository schoolRoleRepository;


    // GET ROLE MODULES

    @Override
    @Transactional(readOnly = true)
    public List<RoleModuleResponse> getRoleModules(String schoolId, Long roleId) {

        log.debug("Fetching role modules. schoolId={}, roleId={}", schoolId, roleId);

        try {

            if (schoolRoleRepository.countRole(roleId, schoolId) == 0) {

                log.warn(
                        "Role not found. schoolId={}, roleId={}",
                        schoolId, roleId
                );

                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "The requested role was not found in your school."
                );
            }

            List<RoleModuleResponse> modules =
                    repository.findRoleModules(roleId, schoolId)
                            .stream()
                            .map(module -> new RoleModuleResponse(
                                    module.getSchoolModuleMappingId(),
                                    module.getModuleId(),
                                    module.getModuleKey(),
                                    module.getModuleName()

                            ))
                            .toList();

            log.debug(
                    "Fetched {} modules. schoolId={}, roleId={}",
                    modules.size(), schoolId, roleId
            );

            return modules;

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to fetch role modules. schoolId={}, roleId={}",
                    schoolId, roleId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to fetch role permissions. "
                            + "Please try again later."
            );
        }
    }


    // UPDATE ROLE MODULES

    @Override
    @Transactional
    public void updateRoleModules(
            String schoolId,
            Long userId,
            Long roleId,
            UpdateRoleModulesRequest request) {

        Set<Long> mappingIds =
                request.schoolModuleMappingIds();

        log.info(
                "Updating role modules. schoolId={}, roleId={}, "
                        + "modifiedBy={}, selectedModuleCount={}",
                schoolId, roleId, userId, mappingIds.size()
        );

        try {

            // Validate and lock the role

            repository.lockRole(roleId, schoolId)
                    .orElseThrow(() -> {

                        log.warn(
                                "Invalid role update request. "
                                        + "schoolId={}, roleId={}",
                                schoolId, roleId
                        );

                        return new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "The requested role was not found "
                                        + "in your school."
                        );
                    });


            // Empty selection means remove all permissions

            if (mappingIds.isEmpty()) {

                int deactivated =
                        repository.deactivateAllModules(
                                roleId,
                                schoolId,
                                userId
                        );

                log.info(
                        "All role modules deactivated. "
                                + "schoolId={}, roleId={}, count={}",
                        schoolId, roleId, deactivated
                );

                return;
            }


            // Validate all selected modules in one query

            List<Long> validMappingIds =
                    repository.findValidMappingIds(
                            schoolId,
                            mappingIds
                    );

            if (validMappingIds.size() != mappingIds.size()) {

                log.warn(
                        "Invalid module assignment. "
                                + "schoolId={}, roleId={}, "
                                + "requestedCount={}, validCount={}",
                        schoolId,
                        roleId,
                        mappingIds.size(),
                        validMappingIds.size()
                );

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "One or more selected modules are unavailable "
                                + "for your school. Please refresh "
                                + "the module list and try again."
                );
            }


            // Deactivate modules which are no longer selected

            int deactivated =
                    repository.deactivateUnselectedModules(
                            roleId,
                            schoolId,
                            mappingIds,
                            userId
                    );


            // Insert or reactivate selected modules

            repository.assignModules(
                    roleId,
                    schoolId,
                    mappingIds,
                    userId
            );

            log.info(
                    "Role modules updated successfully. "
                            + "schoolId={}, roleId={}, modifiedBy={}, "
                            + "selectedCount={}, deactivatedCount={}",
                    schoolId,
                    roleId,
                    userId,
                    mappingIds.size(),
                    deactivated
            );

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to update role modules. "
                            + "schoolId={}, roleId={}",
                    schoolId, roleId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to save role permissions. "
                            + "Please try again later."
            );
        }
    }
}