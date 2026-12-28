package com.example.evergreenschool.controller;

import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.StudentDetailsResponse;
import com.example.evergreenschool.dto.StudentRegistrationRequest;
import com.example.evergreenschool.dto.StudentRegistrationResponse;
import com.example.evergreenschool.dto.StudentStatusRequest;
import com.example.evergreenschool.dto.StudentSummaryResponse;
import com.example.evergreenschool.dto.StudentUpdateRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.StudentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.Map;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/students/school/{schoolId}")
@PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:STUDENT_MGMT')")
public class StudentController {

    private final StudentService studentService;

    private final SchoolAccessGuard schoolAccessGuard;


    // REGISTER STUDENT, WITH GUARDIANS AND CLASS

    @PostMapping
    public ResponseEntity<StudentRegistrationResponse> registerStudent(
            @PathVariable Long schoolId,
            @Valid @RequestBody StudentRegistrationRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        StudentRegistrationResponse student =
                studentService.registerStudent(schoolId, request, user);

        return ResponseEntity.created(
                ServletUriComponentsBuilder.fromCurrentRequest()
                        .path("/{id}")
                        .buildAndExpand(student.id())
                        .toUri()
        ).body(student);
    }


    // GET STUDENTS OF A SCHOOL, PAGE BY PAGE

    @GetMapping
    public ResponseEntity<Page<StudentSummaryResponse>> getStudents(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @RequestParam(required = false) @Min(1) Long classId,
            @RequestParam(required = false) StudentStatus status,
            @RequestParam(required = false) @Size(max = 100) String search,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(studentService.getStudents(
                schoolId, yearId, classId, status, search,
                PageRequest.of(page, size)));
    }


    // GET STUDENT BY ID

    @GetMapping("/{studentId}")
    public ResponseEntity<StudentDetailsResponse> getStudent(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long studentId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(studentService.getStudent(schoolId, studentId));
    }


    // UPDATE DETAILS, GUARDIANS AND CLASS

    @PutMapping("/{studentId}")
    public ResponseEntity<Map<String, String>> updateStudent(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long studentId,
            @Valid @RequestBody StudentUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        studentService.updateStudent(schoolId, studentId, request, user);

        return ResponseEntity.ok(Map.of("message", "Student updated successfully."));
    }


    // CHANGE STATUS

    @PatchMapping("/{studentId}/status")
    public ResponseEntity<Map<String, String>> updateStatus(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long studentId,
            @Valid @RequestBody StudentStatusRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        studentService.updateStatus(schoolId, studentId, request.status(), user);

        return ResponseEntity.ok(Map.of("message", "Student status updated successfully."));
    }
}
