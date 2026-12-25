package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.SchoolRoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/school-roles")
@PreAuthorize("hasAnyAuthority('IT_ADMIN', 'ROLE_MANAGEMENT')")
public class SchoolRoleController {

    private final SchoolRoleService schoolRoleService;


    // CREATE ROLE

    @PostMapping("/school/{schoolId}")
    public ResponseEntity<Map<String, String>> createRole(
            @PathVariable String schoolId,
            @Valid @RequestBody CreateSchoolRoleRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolAccess(user, schoolId);

        schoolRoleService.createRole(
                schoolId,
                user.userId(),
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of(
                        "message", "Role created successfully."
                ));
    }


    // GET ALL ROLES

    @GetMapping("/school/{schoolId}")
    public ResponseEntity<List<SchoolRoleResponse>> getAllRoles(
            @PathVariable String schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolAccess(user, schoolId);

        return ResponseEntity.ok(
                schoolRoleService.getAllRoles(schoolId)
        );
    }


    // GET ROLE BY ID

    @GetMapping("/school/{schoolId}/{roleId}")
    public ResponseEntity<SchoolRoleResponse> getRoleById(
            @PathVariable String schoolId,
            @PathVariable Long roleId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolAccess(user, schoolId);

        return ResponseEntity.ok(
                schoolRoleService.getRoleById(
                        schoolId,
                        roleId
                )
        );
    }


    // UPDATE ROLE

    @PutMapping("/school/{schoolId}/{roleId}")
    public ResponseEntity<Map<String, String>> updateRole(
            @PathVariable String schoolId,
            @PathVariable Long roleId,
            @Valid @RequestBody UpdateSchoolRoleRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolAccess(user, schoolId);

        schoolRoleService.updateRole(
                schoolId,
                user.userId(),
                roleId,
                request
        );

        return ResponseEntity.ok(
                Map.of(
                        "message", "Role updated successfully."
                )
        );
    }


    // VALIDATE SCHOOL ACCESS

    private void validateSchoolAccess(
            AuthenticatedUser user,
            String schoolId) {

        if (user == null) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Your session has expired. Please log in again."
            );
        }

        if (schoolId == null || schoolId.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please provide a valid school ID."
            );
        }

        if (user.schoolId() != null
                && !user.schoolId().equals(schoolId)) {

            log.warn(
                    "Cross-school role access denied. "
                            + "userId={}, requestedSchoolId={}",
                    user.userId(), schoolId
            );

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot manage roles belonging to another school."
            );
        }
    }
}