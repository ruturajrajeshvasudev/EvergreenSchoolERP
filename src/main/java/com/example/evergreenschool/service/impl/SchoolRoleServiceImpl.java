package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.FixedRole;
import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.repository.SchoolRoleRepository;
import com.example.evergreenschool.repository.projection.SchoolRoleProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.SchoolRoleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolRoleServiceImpl implements SchoolRoleService {

    private final SchoolRoleRepository repository;


    // CREATE ROLE

    // The first role of a school is always Super Admin. SchoolService makes it together
    // with the school, so this only adds it to a school that somehow lost it.

    @Override
    @Transactional
    public void createRole(
            Long schoolId,
            AuthenticatedUser actor,
            CreateSchoolRoleRequest request) {

        String roleName = clean(request.roleName());
        boolean superAdmin = FixedRole.isSuperAdmin(roleName);

        if (superAdmin) {
            if (!actor.itAdmin()) {
                throw error(HttpStatus.FORBIDDEN,
                        "Only the IT admin can create the Super Admin role.");
            }

            roleName = FixedRole.SUPER_ADMIN;
        }

        try {
            int createdRows = repository.createRole(
                    schoolId, roleName, superAdmin, actor.userId());

            if (createdRows == 0) {
                throw superAdmin
                        ? error(HttpStatus.NOT_FOUND, "The school was not found.")
                        : error(HttpStatus.CONFLICT,
                        "The first role of a school must be Super Admin. "
                                + "Please create the Super Admin role first.");
            }
        } catch (DataIntegrityViolationException exception) {
            throw duplicateName(exception);
        }

        log.info("School role created. schoolId={}, by={}", schoolId, actor.userId());
    }


    // GET ALL ROLES

    @Override
    public List<SchoolRoleResponse> getAllRoles(Long schoolId) {

        return repository.findAllBySchoolId(schoolId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }


    // GET ROLE BY ID

    @Override
    public SchoolRoleResponse getRoleById(Long schoolId, Long roleId) {

        return repository.findRoleById(roleId, schoolId)
                .map(this::mapToResponse)
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND,
                        "The requested role was not found."));
    }


    // UPDATE ROLE

    // READ_COMMITTED: the number of people has to be the one after the lock
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateRole(
            Long schoolId,
            Long userId,
            Long roleId,
            UpdateSchoolRoleRequest request) {

        String roleName = clean(request.roleName());
        boolean superAdminName = FixedRole.isSuperAdmin(roleName);

        if ("INACTIVE".equals(request.status())) {
            requireUnused(schoolId, roleId);
        }

        try {
            // No other role can be renamed to Super Admin
            int updatedRows = superAdminName ? 0 : repository.updateRole(
                    roleId, schoolId, roleName, request.status(), userId);

            if (updatedRows == 0) {
                requireUnchangedSuperAdmin(schoolId, roleId, superAdminName, request.status());
                return;
            }
        } catch (DataIntegrityViolationException exception) {
            throw duplicateName(exception);
        }

        log.info("School role updated. schoolId={}, roleId={}, status={}, by={}",
                schoolId, roleId, request.status(), userId);
    }

    // Otherwise people would lose their access without anybody noticing. A role that
    // is inactive already can still be renamed.
    private void requireUnused(Long schoolId, Long roleId) {

        repository.lockRole(roleId, schoolId)
                .flatMap(id -> repository.findRoleById(id, schoolId))
                .filter(role -> !FixedRole.isSuperAdmin(role.getRoleName()))
                .filter(role -> "ACTIVE".equals(role.getStatus()) && role.getUserCount() > 0)
                .ifPresent(role -> {
                    throw error(HttpStatus.CONFLICT,
                            (role.getUserCount() == 1
                                    ? "1 person has this role. "
                                    : role.getUserCount() + " people have this role. ")
                                    + "Take it away from them first, then make it inactive.");
                });
    }

    // Extra query only to explain why nothing was changed. Saving the Super Admin
    // role as it is does no harm.
    private void requireUnchangedSuperAdmin(
            Long schoolId, Long roleId, boolean superAdminName, String status) {

        Optional<SchoolRoleProjection> role = repository.findRoleById(roleId, schoolId);

        if (role.isEmpty()) {
            throw error(HttpStatus.NOT_FOUND, "The role was not found in your school.");
        }

        if (!superAdminName
                || !FixedRole.isSuperAdmin(role.get().getRoleName())
                || !"ACTIVE".equals(status)) {
            throw error(HttpStatus.CONFLICT,
                    "Super Admin is a fixed role. It cannot be renamed or "
                            + "made inactive, and no other role can take its name.");
        }
    }


    // HELPERS

    // "Super  Admin" and "Super Admin" are the same name
    private static String clean(String roleName) {
        return roleName.strip().replaceAll("\\s+", " ");
    }

    private SchoolRoleResponse mapToResponse(SchoolRoleProjection role) {
        return new SchoolRoleResponse(
                role.getId(),
                role.getSchoolId(),
                role.getRoleName(),
                role.getStatus(),
                FixedRole.isSuperAdmin(role.getRoleName()),
                role.getUserCount()
        );
    }

    // Any other database error is left to GlobalExceptionHandler
    private static RuntimeException duplicateName(DataIntegrityViolationException exception) {
        return DatabaseErrors.isDuplicateEntry(exception)
                ? error(HttpStatus.CONFLICT,
                "A role with this name already exists in your school. "
                        + "Please enter a different role name.")
                : exception;
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
