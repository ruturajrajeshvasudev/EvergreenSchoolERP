package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.CreateSchoolRoleRequest;
import com.example.evergreenschool.dto.SchoolRoleResponse;
import com.example.evergreenschool.dto.UpdateSchoolRoleRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.SchoolRoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/school-roles")
public class SchoolRoleController {

    private final SchoolRoleService schoolRoleService;

    private final SchoolAccessGuard schoolAccessGuard;


    // CREATE ROLE

    @PostMapping("/school/{schoolId}")
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<Map<String, String>> createRole(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateSchoolRoleRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        schoolRoleService.createRole(
                schoolId,
                user,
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
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<List<SchoolRoleResponse>> getAllRoles(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                schoolRoleService.getAllRoles(schoolId)
        );
    }


    // GET ROLE BY ID

    @GetMapping("/school/{schoolId}/{roleId}")
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<SchoolRoleResponse> getRoleById(
            @PathVariable Long schoolId,
            @PathVariable Long roleId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                schoolRoleService.getRoleById(
                        schoolId,
                        roleId
                )
        );
    }


    // UPDATE ROLE

    @PutMapping("/school/{schoolId}/{roleId}")
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<Map<String, String>> updateRole(
            @PathVariable Long schoolId,
            @PathVariable Long roleId,
            @Valid @RequestBody UpdateSchoolRoleRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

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
}
