package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ModuleResponse;
import com.example.evergreenschool.service.ModuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/modules")
public class ModuleController {

    private final ModuleService moduleService;

    // Everything the ERP offers. Schools see only what they have purchased,
    // through /api/v1/school-modules/{schoolId} and /api/v1/users/me.

    @GetMapping
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    public ResponseEntity<List<ModuleResponse>> getAllModules() {

        return ResponseEntity.ok(
                moduleService.getAllModules()
        );
    }
}