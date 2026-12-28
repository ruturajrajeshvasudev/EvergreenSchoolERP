package com.example.evergreenschool.controller;

import com.example.evergreenschool.domain.LeaveStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.LeaveService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Set;

// Employees need no role. The service allows them only their own leave, or the leave
// of their team.

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/hrms")
public class LeaveController {

    private static final Set<String> HR_AUTHORITIES = Set.of("IT_ADMIN", "MODULE:HRMS");

    private static final String IS_HR = "hasAnyAuthority('IT_ADMIN', 'MODULE:HRMS')";

    // Every employee of a school that has purchased HRMS, also without a role
    private static final String IS_EMPLOYEE = "hasAuthority('SCHOOL_HAS:HRMS')";

    private static final String IS_EMPLOYEE_OR_IT_ADMIN =
            "hasAnyAuthority('IT_ADMIN', 'SCHOOL_HAS:HRMS')";

    private final LeaveService leaveService;

    private final SchoolAccessGuard schoolAccessGuard;


    // MY BALANCE OF EVERY LEAVE TYPE, THIS LEAVE YEAR

    @GetMapping("/me/leave-balance")
    @PreAuthorize(IS_EMPLOYEE)
    public ResponseEntity<MyLeaveBalanceResponse> getMyBalance(
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(leaveService.getMyBalance(user));
    }


    // MY LEAVES, THE LATEST FIRST

    @GetMapping("/me/leaves")
    @PreAuthorize(IS_EMPLOYEE)
    public ResponseEntity<Page<LeaveRequestResponse>> getMyLeaves(
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(leaveService.getMyLeaves(user, PageRequest.of(page, size)));
    }


    // APPLY FOR LEAVE

    @PostMapping("/me/leaves")
    @PreAuthorize(IS_EMPLOYEE)
    public ResponseEntity<AppliedLeaveResponse> applyForMyself(
            @Valid @RequestBody ApplyLeaveRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(leaveService.applyForMyself(request, user));
    }


    // REQUESTS THAT WAIT FOR ME, AS MANAGER OR HR

    @GetMapping("/approvals")
    @PreAuthorize(IS_EMPLOYEE)
    public ResponseEntity<Page<LeaveRequestResponse>> getApprovals(
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication authentication) {

        return ResponseEntity.ok(leaveService.getApprovals(
                user, isHr(authentication), PageRequest.of(page, size)));
    }


    // APPROVE OR REJECT

    @PatchMapping("/leaves/{leaveId}/decision")
    @PreAuthorize(IS_EMPLOYEE_OR_IT_ADMIN)
    public ResponseEntity<LeaveStatusResponse> decide(
            @PathVariable @Min(1) Long leaveId,
            @Valid @RequestBody LeaveDecisionRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication authentication) {

        return ResponseEntity.ok(leaveService.decide(
                leaveId, request, user, isHr(authentication)));
    }


    // CANCEL MY LEAVE. HR can cancel the leave of others.

    @PatchMapping("/leaves/{leaveId}/cancel")
    @PreAuthorize(IS_EMPLOYEE_OR_IT_ADMIN)
    public ResponseEntity<LeaveStatusResponse> cancel(
            @PathVariable @Min(1) Long leaveId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication authentication) {

        return ResponseEntity.ok(leaveService.cancel(leaveId, user, isHr(authentication)));
    }


    // GET ALL LEAVES OF A SCHOOL

    @GetMapping("/school/{schoolId}/leaves")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Page<LeaveRequestResponse>> getLeaves(
            @PathVariable Long schoolId,
            @RequestParam(required = false) Set<LeaveStatus> status,
            @RequestParam(required = false) @Min(1) Long userId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(leaveService.getLeaves(
                schoolId, status, userId, from, to, PageRequest.of(page, size)));
    }


    // APPLY FOR AN EMPLOYEE, FOR EXAMPLE ONE WITHOUT A LOGIN

    @PostMapping("/school/{schoolId}/leaves")
    @PreAuthorize(IS_HR)
    public ResponseEntity<AppliedLeaveResponse> applyForEmployee(
            @PathVariable Long schoolId,
            @Valid @RequestBody ApplyLeaveRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(leaveService.applyForEmployee(schoolId, request, user));
    }


    // GET THE BALANCES OF ALL EMPLOYEES

    @GetMapping("/school/{schoolId}/leave-balances")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Page<EmployeeLeaveBalanceResponse>> getBalances(
            @PathVariable Long schoolId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                leaveService.getBalances(schoolId, PageRequest.of(page, size)));
    }


    private static boolean isHr(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> HR_AUTHORITIES.contains(authority.getAuthority()));
    }
}
