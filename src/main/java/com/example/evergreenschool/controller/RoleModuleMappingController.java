package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.RoleModuleMappingService;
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
@RequestMapping("/api/v1/school-roles/{roleId}/modules")
@PreAuthorize("hasAuthority('ROLE_MANAGEMENT')")
public class RoleModuleMappingController {

    private final RoleModuleMappingService service;


    // GET ROLE MODULES

    @GetMapping
    public ResponseEntity<List<RoleModuleResponse>>
    getRoleModules(

            @PathVariable Long roleId,

            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolUser(user);

        return ResponseEntity.ok(
                service.getRoleModules(
                        user.schoolId(),
                        roleId
                )
        );
    }


    // UPDATE ROLE MODULES

    @PutMapping
    public ResponseEntity<Map<String, String>>
    updateRoleModules(

            @PathVariable Long roleId,

            @Valid @RequestBody UpdateRoleModulesRequest request,

            @AuthenticationPrincipal AuthenticatedUser user) {

        validateSchoolUser(user);

        service.updateRoleModules(
                user.schoolId(),
                user.userId(),
                roleId,
                request
        );

        return ResponseEntity.ok(
                Map.of(
                        "message",
                        "Role permissions updated successfully."
                )
        );
    }


    private void validateSchoolUser(AuthenticatedUser user) {

        if (user == null) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Your session has expired. Please log in again."
            );
        }

        if (user.schoolId() == null
                || user.schoolId().isBlank()) {

            log.warn(
                    "Role module access without school context. userId={}",
                    user.userId()
            );

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You must be associated with a school "
                            + "to manage role permissions."
            );
        }
    }
}