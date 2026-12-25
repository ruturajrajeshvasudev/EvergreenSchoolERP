package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.SchoolModuleResponse;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.SchoolModuleMappingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/school-modules")
public class SchoolModuleMappingController {

    private final SchoolModuleMappingService service;

    @GetMapping("/{schoolId}")
    public ResponseEntity<List<SchoolModuleResponse>>
    getSchoolModules(
            @PathVariable String schoolId,
            @AuthenticationPrincipal AuthenticatedUser user
    ) {

        log.debug(
                "School module request received for schoolId={}",
                schoolId
        );

        if (user == null) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Your session is invalid or has expired. "
                            + "Please log in again."
            );
        }

        if (user.schoolId() != null
                && !user.schoolId().equals(schoolId)) {

            log.warn(
                    "Cross-school module access denied. "
                            + "userId={}, requestedSchoolId={}",
                    user.userId(),
                    schoolId
            );

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to access "
                            + "modules belonging to another school."
            );
        }

        return ResponseEntity.ok(
                service.getSchoolModules(schoolId)
        );
    }
}