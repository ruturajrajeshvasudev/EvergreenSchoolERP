package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ClassFeeStructuresResponse;
import com.example.evergreenschool.dto.CreateFeeStructureRequest;
import com.example.evergreenschool.dto.CreateFeeTypeRequest;
import com.example.evergreenschool.dto.FeeTypeResponse;
import com.example.evergreenschool.dto.UpdateFeeStructureRequest;
import com.example.evergreenschool.dto.UpdateFeeTypeRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.FeeStructureService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/fees/school/{schoolId}")
@PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:FEE_MGMT')")
public class FeeStructureController {

    private final FeeStructureService feeStructureService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET ALL FEE TYPES OF A SCHOOL

    @GetMapping("/types")
    public ResponseEntity<List<FeeTypeResponse>> getFeeTypes(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(feeStructureService.getFeeTypes(schoolId));
    }


    // CREATE FEE TYPE

    @PostMapping("/types")
    public ResponseEntity<Map<String, String>> createFeeType(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateFeeTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        feeStructureService.createFeeType(schoolId, user.userId(), request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("message", "Fee created successfully."));
    }


    // UPDATE FEE TYPE, OR MAKE IT INACTIVE

    @PutMapping("/types/{typeId}")
    public ResponseEntity<Map<String, String>> updateFeeType(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long typeId,
            @Valid @RequestBody UpdateFeeTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        feeStructureService.updateFeeType(schoolId, user.userId(), typeId, request);

        return ResponseEntity.ok(Map.of("message", "Fee updated successfully."));
    }


    // GET THE FEE STRUCTURES OF ALL CLASSES OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping("/structures")
    public ResponseEntity<List<ClassFeeStructuresResponse>> getStructures(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(feeStructureService.getStructures(schoolId, yearId));
    }


    // CREATE A FEE STRUCTURE FOR ONE OR MORE CLASSES

    @PostMapping("/structures")
    public ResponseEntity<Map<String, String>> createStructures(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateFeeStructureRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        feeStructureService.createStructures(schoolId, user.userId(), request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("message", "Fee structure created successfully."));
    }


    // UPDATE A FEE STRUCTURE, OR MAKE IT INACTIVE

    @PutMapping("/structures/{structureId}")
    public ResponseEntity<Map<String, String>> updateStructure(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long structureId,
            @Valid @RequestBody UpdateFeeStructureRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        feeStructureService.updateStructure(schoolId, user.userId(), structureId, request);

        return ResponseEntity.ok(Map.of("message", "Fee structure updated successfully."));
    }
}
