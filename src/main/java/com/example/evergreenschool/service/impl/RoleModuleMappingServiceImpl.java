package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.FixedRole;
import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;
import com.example.evergreenschool.repository.RoleModuleMappingRepository;
import com.example.evergreenschool.repository.SchoolRoleRepository;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.RoleModuleMappingService;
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
public class RoleModuleMappingServiceImpl
        implements RoleModuleMappingService {

    private final RoleModuleMappingRepository repository;
    private final SchoolRoleRepository schoolRoleRepository;


    // SCHOOL OF A ROLE

    @Override
    public Long getSchoolIdOfRole(Long roleId) {

        return schoolRoleRepository.findSchoolIdByRoleId(roleId)
                .orElseThrow(() -> notFound("The requested role was not found."));
    }


    // GET ROLE MODULES

    @Override
    public List<RoleModuleResponse> getRoleModules(Long schoolId, Long roleId) {

        List<RoleModuleResponse> modules = repository.findRoleModules(roleId, schoolId)
                .stream()
                .map(module -> new RoleModuleResponse(
                        module.getSchoolModuleMappingId(),
                        module.getModuleId(),
                        module.getModuleKey(),
                        module.getModuleName()
                ))
                .toList();

        // Extra query only when there is nothing to return
        if (modules.isEmpty()
                && schoolRoleRepository.countRole(roleId, schoolId) == 0) {
            throw notFound("The requested role was not found in your school.");
        }

        return modules;
    }


    // UPDATE ROLE MODULES

    // READ_COMMITTED: with MySQL's default, saving two new roles at the same moment
    // can lock each other out, and one of them fails
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateRoleModules(
            AuthenticatedUser user,
            Long roleId,
            UpdateRoleModulesRequest request) {

        Long userId = user.userId();
        Set<Long> mappingIds = request.schoolModuleMappingIds();

        // Lock the role. A school user can only use roles of their own
        // school, and the IT admin can use the roles of any school.
        Long schoolId = repository.lockRole(roleId)
                .filter(roleSchoolId -> user.itAdmin()
                        || roleSchoolId.equals(user.schoolId()))
                .orElseThrow(() -> notFound(
                        "The requested role was not found in your school."));

        // What the head of a school can use is decided by the IT admin
        if (!user.itAdmin()
                && schoolRoleRepository.findRoleById(roleId, schoolId)
                .filter(role -> FixedRole.isSuperAdmin(role.getRoleName()))
                .isPresent()) {

            log.warn("Change of the Super Admin modules refused. schoolId={}, by={}",
                    schoolId, userId);
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the IT admin can change the modules of the Super Admin."
            );
        }

        // Empty selection means remove all permissions
        if (mappingIds.isEmpty()) {
            repository.deactivateAllModules(roleId, schoolId, userId);
        } else {
            // Validate all selected modules in one query
            if (repository.findValidMappingIds(schoolId, mappingIds).size()
                    != mappingIds.size()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "One or more selected modules are unavailable "
                                + "for your school. Please refresh "
                                + "the module list and try again."
                );
            }

            repository.deactivateRemovedModules(roleId, schoolId, mappingIds, userId);
            repository.assignModules(roleId, schoolId, mappingIds, userId);
        }

        log.info("Role modules updated. schoolId={}, roleId={}, modules={}, by={}",
                schoolId, roleId, mappingIds.size(), userId);
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
