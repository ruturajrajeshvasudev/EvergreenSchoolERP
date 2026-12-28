package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.AssignTeacherRequest;
import com.example.evergreenschool.dto.CreateSubjectRequest;
import com.example.evergreenschool.dto.SubjectResponse;
import com.example.evergreenschool.dto.TeacherOptionResponse;
import com.example.evergreenschool.dto.UpdateSubjectRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.SubjectService;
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
@RequestMapping("/api/v1/academics/school/{schoolId}/subjects")
public class SubjectController {

    private static final String CAN_MANAGE_ACADEMICS =
            "hasAnyAuthority('IT_ADMIN', 'MODULE:ACADEMIC_MGMT')";

    private final SubjectService subjectService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET ALL SUBJECTS OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<List<SubjectResponse>> getSubjects(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(subjectService.getSubjects(schoolId, yearId));
    }


    // GET WHAT I TEACH THIS YEAR. For every employee, also without a role.

    @GetMapping("/mine")
    public ResponseEntity<List<SubjectResponse>> getMySubjects(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(subjectService.getMySubjects(schoolId, user.userId()));
    }


    // GET THE STAFF WHO CAN BE SELECTED AS TEACHER

    @GetMapping("/teachers")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<List<TeacherOptionResponse>> getTeachers(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(subjectService.getTeachers(schoolId));
    }


    // GET WHAT ONE TEACHER TEACHES THIS YEAR

    @GetMapping("/teachers/{teacherId}")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<List<SubjectResponse>> getSubjectsOfTeacher(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long teacherId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(subjectService.getSubjectsOfTeacher(schoolId, teacherId));
    }


    // CREATE A SUBJECT FOR ONE OR MORE CLASSES

    @PostMapping
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> createSubject(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateSubjectRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        subjectService.createSubject(schoolId, user.userId(), request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("message", "Subject created successfully."));
    }


    // UPDATE SUBJECT, CHANGE ITS TEACHER, OR MAKE IT INACTIVE

    @PutMapping("/{subjectId}")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> updateSubject(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long subjectId,
            @Valid @RequestBody UpdateSubjectRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        subjectService.updateSubject(schoolId, user.userId(), subjectId, request);

        return ResponseEntity.ok(Map.of("message", "Subject updated successfully."));
    }


    // SET ONLY THE TEACHER OF A SUBJECT

    @PatchMapping("/{subjectId}/teacher")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<Map<String, String>> assignTeacher(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long subjectId,
            @Valid @RequestBody AssignTeacherRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        subjectService.assignTeacher(schoolId, user.userId(), subjectId, request.teacherId());

        return ResponseEntity.ok(Map.of("message", "Teacher added to the subject successfully."));
    }
}
