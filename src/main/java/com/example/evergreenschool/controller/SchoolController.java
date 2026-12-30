package com.example.evergreenschool.controller;


import com.example.evergreenschool.dto.SchoolCreateRequest;
import com.example.evergreenschool.dto.SchoolResponse;
import com.example.evergreenschool.dto.SchoolUpdateRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.SchoolService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/schools")
@Validated
public class SchoolController {

    private final SchoolService schoolService;

    public SchoolController(SchoolService schoolService) {
        this.schoolService = schoolService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    public ResponseEntity<SchoolResponse> create(
            @Valid @RequestBody SchoolCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        SchoolResponse created = schoolService.createSchool(request, user);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    public ResponseEntity<SchoolResponse> getById(
            @PathVariable @Min(1) Long id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(schoolService.getSchoolById(id, user));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    public ResponseEntity<Page<SchoolResponse>> getAll(
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "id")
            @Pattern(regexp = "[A-Za-z]{1,50}", message = "Invalid field name.") String sortBy,
            @RequestParam(defaultValue = "DESC") Sort.Direction direction
    ) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, sortBy));
        return ResponseEntity.ok(schoolService.getAllSchools(pageable));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    public ResponseEntity<SchoolResponse> update(
            @PathVariable @Min(1) Long id,
            @Valid @RequestBody SchoolUpdateRequest request
    ) {
        return ResponseEntity.ok(schoolService.updateSchool(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('IT_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable @Min(1) Long id) {
        schoolService.deleteSchool(id);
    }
}

