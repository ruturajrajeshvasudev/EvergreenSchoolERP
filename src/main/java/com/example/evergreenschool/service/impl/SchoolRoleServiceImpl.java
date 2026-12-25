package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;
import com.example.evergreenschool.repository.SchoolRoleRepository;
import com.example.evergreenschool.repository.projection.SchoolRoleProjection;
import com.example.evergreenschool.service.SchoolRoleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolRoleServiceImpl implements SchoolRoleService {

    private final SchoolRoleRepository repository;


    // CREATE ROLE

    @Override
    @Transactional
    public void createRole(
            String schoolId,
            Long userId,
            CreateSchoolRoleRequest request) {

        String roleName = request.roleName().strip();

        log.info(
                "Creating school role. schoolId={}, createdBy={}",
                schoolId, userId
        );

        try {

            repository.createRole(
                    schoolId,
                    roleName,
                    userId
            );

            log.info(
                    "School role created successfully. schoolId={}, createdBy={}",
                    schoolId, userId
            );

        } catch (DataIntegrityViolationException exception) {

            throw handleIntegrityViolation(
                    exception, schoolId
            );

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to create school role. schoolId={}",
                    schoolId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to create the role. Please try again later."
            );
        }
    }


    // GET ALL ROLES

    @Override
    @Transactional(readOnly = true)
    public List<SchoolRoleResponse> getAllRoles(
            String schoolId) {

        log.debug(
                "Fetching school roles. schoolId={}",
                schoolId
        );

        try {

            List<SchoolRoleResponse> roles =
                    repository.findAllBySchoolId(schoolId)
                            .stream()
                            .map(this::mapToResponse)
                            .toList();

            log.debug(
                    "Fetched {} roles. schoolId={}",
                    roles.size(), schoolId
            );

            return roles;

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to fetch school roles. schoolId={}",
                    schoolId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to fetch school roles. Please try again later."
            );
        }
    }


    // GET ROLE BY ID

    @Override
    @Transactional(readOnly = true)
    public SchoolRoleResponse getRoleById(
            String schoolId,
            Long roleId) {

        log.debug(
                "Fetching role. schoolId={}, roleId={}",
                schoolId, roleId
        );

        try {

            return repository.findRoleById(roleId, schoolId)
                    .map(this::mapToResponse)
                    .orElseThrow(() -> {

                        log.warn(
                                "Role not found. schoolId={}, roleId={}",
                                schoolId, roleId
                        );

                        return new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "The requested role was not found."
                        );
                    });

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to fetch role. schoolId={}, roleId={}",
                    schoolId, roleId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to fetch role details. Please try again later."
            );
        }
    }


    // UPDATE ROLE

    @Override
    @Transactional
    public void updateRole(
            String schoolId,
            Long userId,
            Long roleId,
            UpdateSchoolRoleRequest request) {

        String roleName = request.roleName().strip();

        log.info(
                "Updating role. schoolId={}, roleId={}, modifiedBy={}",
                schoolId, roleId, userId
        );

        try {

            int updatedRows = repository.updateRole(
                    roleId,
                    schoolId,
                    roleName,
                    request.status(),
                    userId
            );

            if (updatedRows == 0) {

                log.warn(
                        "Role update failed. Role not found. schoolId={}, roleId={}",
                        schoolId, roleId
                );

                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "The role was not found in your school."
                );
            }

            log.info(
                    "Role updated successfully. schoolId={}, roleId={}, status={}",
                    schoolId, roleId, request.status()
            );

        } catch (DataIntegrityViolationException exception) {

            throw handleIntegrityViolation(
                    exception, schoolId
            );

        } catch (DataAccessException exception) {

            log.error(
                    "Failed to update role. schoolId={}, roleId={}",
                    schoolId, roleId, exception
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to update the role. Please try again later."
            );
        }
    }


    // MAP PROJECTION TO RESPONSE

    private SchoolRoleResponse mapToResponse(
            SchoolRoleProjection role) {

        return new SchoolRoleResponse(
                role.getId(),
                role.getSchoolId(),
                role.getRoleName(),
                role.getStatus()
        );
    }


    // HANDLE DATABASE CONSTRAINT VIOLATIONS

    private ResponseStatusException handleIntegrityViolation(
            DataIntegrityViolationException exception,
            String schoolId) {

        Throwable cause = exception.getMostSpecificCause();

        // MySQL error code 1062 = Duplicate entry

        if (cause instanceof SQLException sqlException
                && sqlException.getErrorCode() == 1062) {

            log.warn(
                    "Duplicate school role name. schoolId={}",
                    schoolId
            );

            return new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A role with this name already exists in your school. "
                            + "Please enter a different role name."
            );
        }

        log.error(
                "Role database constraint violation. schoolId={}",
                schoolId, exception
        );

        return new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Unable to save the role. Please try again later."
        );
    }
}