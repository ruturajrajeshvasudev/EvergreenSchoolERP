package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.dto.UpdateSchoolModulesRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.evergreenschool.service.SchoolModuleMappingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/school-modules")
public class SchoolModuleMappingController {

    private final SchoolModuleMappingService service;

    private final SchoolAccessGuard schoolAccessGuard;

    @GetMapping("/{schoolId}")
    @PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:ROLE_MANAGEMENT')")
    public ResponseEntity<List<SchoolModuleResponse>>
    getSchoolModules(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user
    ) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                service.getSchoolModules(schoolId)
        );
    }


    // Only the IT admin: a school must not give itself modules it did not purchase

    @PutMapping("/{schoolId}")
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    public ResponseEntity<Map<String, String>>
    updateSchoolModules(
            @PathVariable Long schoolId,
            @Valid @RequestBody UpdateSchoolModulesRequest request,
            @AuthenticationPrincipal AuthenticatedUser user
    ) {

        service.updateSchoolModules(user, schoolId, request);

        return ResponseEntity.ok(
                Map.of("message", "School modules updated successfully.")
        );
    }
}