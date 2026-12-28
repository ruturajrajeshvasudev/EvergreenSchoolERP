package com.example.evergreenschool.controller;

import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.EligibleStudentResponse;
import com.example.evergreenschool.dto.FeeAssignmentRequest;
import com.example.evergreenschool.dto.FeeAssignmentResponse;
import com.example.evergreenschool.dto.StudentDuesResponse;
import com.example.evergreenschool.dto.StudentFeeAccountResponse;
import com.example.evergreenschool.dto.UpdateStudentFeeRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.StudentFeeService;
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
public class StudentFeeController {

    private final StudentFeeService studentFeeService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET THE STUDENTS WHO CAN GET A FEE STRUCTURE

    @GetMapping("/structures/{structureId}/students")
    public ResponseEntity<List<EligibleStudentResponse>> getEligibleStudents(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long structureId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                studentFeeService.getEligibleStudents(schoolId, structureId));
    }


    // ASSIGN A FEE STRUCTURE TO THE SELECTED STUDENTS

    @PostMapping("/assignments")
    public ResponseEntity<FeeAssignmentResponse> assignFees(
            @PathVariable Long schoolId,
            @Valid @RequestBody FeeAssignmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                studentFeeService.assignFees(schoolId, user.userId(), request));
    }


    // GET STUDENTS WITH TOTAL, PAID AND DUE, PAGE BY PAGE

    @GetMapping("/students")
    public ResponseEntity<Page<StudentDuesResponse>> getStudentDues(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @RequestParam(required = false) @Min(1) Long classId,
            @RequestParam(required = false) StudentStatus status,
            @RequestParam(required = false) @Size(max = 100) String search,
            @RequestParam(defaultValue = "false") boolean onlyDue,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(studentFeeService.getStudentDues(
                schoolId, yearId, classId, status, search, onlyDue,
                PageRequest.of(page, size)));
    }


    // GET ALL FEES AND PAYMENTS OF ONE STUDENT

    @GetMapping("/students/{studentId}")
    public ResponseEntity<StudentFeeAccountResponse> getStudentAccount(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long studentId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(studentFeeService.getStudentAccount(schoolId, studentId));
    }


    // CHANGE OR CANCEL ONE FEE OF ONE STUDENT

    @PutMapping("/student-fees/{studentFeeId}")
    public ResponseEntity<Map<String, String>> updateStudentFee(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long studentFeeId,
            @Valid @RequestBody UpdateStudentFeeRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        studentFeeService.updateStudentFee(schoolId, user.userId(), studentFeeId, request);

        return ResponseEntity.ok(Map.of("message", "Student fee updated successfully."));
    }
}
