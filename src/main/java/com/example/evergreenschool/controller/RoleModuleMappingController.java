package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.RoleModuleResponse;
import com.example.evergreenschool.dto.UpdateRoleModulesRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.RoleModuleMappingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/school-roles/{roleId}/modules")
public class RoleModuleMappingController {

    private final RoleModuleMappingService service;


    // GET ROLE MODULES

    @GetMapping
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<List<RoleModuleResponse>>
    getRoleModules(

            @PathVariable Long roleId,

            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(
                service.getRoleModules(
                        schoolIdFor(user, roleId),
                        roleId
                )
        );
    }


    // UPDATE ROLE MODULES

    @PutMapping
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<Map<String, String>>
    updateRoleModules(

            @PathVariable Long roleId,

            @Valid @RequestBody UpdateRoleModulesRequest request,

            @AuthenticationPrincipal AuthenticatedUser user) {

        service.updateRoleModules(
                user,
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


    // A school user always works in their own school.
    // The IT admin has no school, so the role decides it.

    private Long schoolIdFor(AuthenticatedUser user, Long roleId) {

        return user.itAdmin()
                ? service.getSchoolIdOfRole(roleId)
                : user.schoolId();
    }
}
