package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.AssignTeacherRequest;
import com.example.evergreenschool.dto.CreateClassRequest;
import com.example.evergreenschool.dto.SchoolClassResponse;
import com.example.evergreenschool.dto.UpdateClassRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.SchoolClassService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1/academics/school/{schoolId}/classes")
public class SchoolClassController {

    private static final String CAN_MANAGE_ACADEMICS =
            "hasAnyAuthority('IT_ADMIN', 'MODULE:ACADEMIC_MGMT')";

    private final SchoolClassService schoolClassService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET ALL CLASSES OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<List<SchoolClassResponse>> getClasses(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(schoolClassService.getClasses(schoolId, yearId));
    }


    // CREATE CLASS

    @PostMapping
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> createClass(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateClassRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        schoolClassService.createClass(schoolId, user.userId(), request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("message", "Class created successfully."));
    }


    // UPDATE CLASS, OR MAKE IT INACTIVE

    @PutMapping("/{classId}")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> updateClass(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody UpdateClassRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        schoolClassService.updateClass(schoolId, user.userId(), classId, request);

        return ResponseEntity.ok(Map.of("message", "Class updated successfully."));
    }


    // SET ONLY THE CLASS TEACHER

    @PatchMapping("/{classId}/class-teacher")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> assignClassTeacher(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody AssignTeacherRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        schoolClassService.assignClassTeacher(
                schoolId, user.userId(), classId, request.teacherId());

        return ResponseEntity.ok(Map.of("message", "Class teacher added successfully."));
    }
}
