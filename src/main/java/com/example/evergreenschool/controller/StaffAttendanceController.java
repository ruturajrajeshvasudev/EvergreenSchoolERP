package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.AttendanceSheetResponse;
import com.example.evergreenschool.dto.MonthlyAttendanceResponse;
import com.example.evergreenschool.dto.MyAttendanceResponse;
import com.example.evergreenschool.dto.SaveAttendanceRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.StaffAttendanceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/hrms")
public class StaffAttendanceController {

    private static final String IS_HR = "hasAnyAuthority('IT_ADMIN', 'MODULE:HRMS')";

    // Every employee of a school that has purchased HRMS, also without a role
    private static final String IS_EMPLOYEE = "hasAuthority('SCHOOL_HAS:HRMS')";

    private final StaffAttendanceService attendanceService;

    private final SchoolAccessGuard schoolAccessGuard;


    // MY ATTENDANCE OF ONE MONTH (THIS MONTH BY DEFAULT). For every employee.

    @GetMapping("/me/attendance")
    @PreAuthorize(IS_EMPLOYEE)
    public ResponseEntity<MyAttendanceResponse> getMyAttendance(
            @RequestParam(required = false) YearMonth month,
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(attendanceService.getMyAttendance(user, month));
    }


    // GET THE SHEET OF ONE DAY (TODAY BY DEFAULT)

    @GetMapping("/school/{schoolId}/attendance")
    @PreAuthorize(IS_HR)
    public ResponseEntity<AttendanceSheetResponse> getSheet(
            @PathVariable Long schoolId,
            @RequestParam(required = false) LocalDate date,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(attendanceService.getSheet(schoolId, date));
    }


    // SAVE OR CORRECT THE ATTENDANCE OF ONE DAY

    @PutMapping("/school/{schoolId}/attendance")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Map<String, String>> save(
            @PathVariable Long schoolId,
            @Valid @RequestBody SaveAttendanceRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        attendanceService.save(schoolId, user.userId(), request);

        return ResponseEntity.ok(Map.of("message", "Attendance saved successfully."));
    }


    // MONTHLY REPORT OF ALL EMPLOYEES (THIS MONTH BY DEFAULT)

    @GetMapping("/school/{schoolId}/attendance/report")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Page<MonthlyAttendanceResponse>> getReport(
            @PathVariable Long schoolId,
            @RequestParam(required = false) YearMonth month,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(attendanceService.getReport(
                schoolId, month, PageRequest.of(page, size)));
    }
}
