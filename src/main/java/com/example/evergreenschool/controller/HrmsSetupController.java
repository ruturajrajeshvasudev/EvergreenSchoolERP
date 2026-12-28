package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.HrmsSetupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

// Weekly offs, leave types and holidays of a school

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/hrms/school/{schoolId}")
public class HrmsSetupController {

    private static final String IS_HR = "hasAnyAuthority('IT_ADMIN', 'MODULE:HRMS')";

    // Every employee of a school that has purchased HRMS, also without a role
    private static final String IS_EMPLOYEE_OR_IT_ADMIN =
            "hasAnyAuthority('IT_ADMIN', 'SCHOOL_HAS:HRMS')";

    private final HrmsSetupService setupService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET THE SETTINGS

    @GetMapping("/settings")
    @PreAuthorize(IS_HR)
    public ResponseEntity<HrmsSettingsResponse> getSettings(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(setupService.getSettings(schoolId));
    }


    // SAVE THE SETTINGS

    @PutMapping("/settings")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Map<String, String>> saveSettings(
            @PathVariable Long schoolId,
            @Valid @RequestBody HrmsSettingsRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        setupService.saveSettings(schoolId, user.userId(), request);

        return message(HttpStatus.OK, "Settings saved successfully.");
    }


    // GET ALL LEAVE TYPES, ALSO INACTIVE ONES

    @GetMapping("/leave-types")
    @PreAuthorize(IS_HR)
    public ResponseEntity<List<LeaveTypeResponse>> getLeaveTypes(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(setupService.getLeaveTypes(schoolId));
    }


    // CREATE LEAVE TYPE

    @PostMapping("/leave-types")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Map<String, String>> createLeaveType(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateLeaveTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        setupService.createLeaveType(schoolId, user.userId(), request);

        return message(HttpStatus.CREATED, "Leave type created successfully.");
    }


    // UPDATE LEAVE TYPE, OR MAKE IT INACTIVE

    @PutMapping("/leave-types/{typeId}")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Map<String, String>> updateLeaveType(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long typeId,
            @Valid @RequestBody UpdateLeaveTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        setupService.updateLeaveType(schoolId, user.userId(), typeId, request);

        return message(HttpStatus.OK, "Leave type updated successfully.");
    }


    // GET THE HOLIDAYS (THIS CALENDAR YEAR BY DEFAULT). Every employee may see them.

    @GetMapping("/holidays")
    @PreAuthorize(IS_EMPLOYEE_OR_IT_ADMIN)
    public ResponseEntity<List<HolidayResponse>> getHolidays(
            @PathVariable Long schoolId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(setupService.getHolidays(schoolId, from, to));
    }


    // ADD A HOLIDAY, OR A RANGE OF DAYS

    @PostMapping("/holidays")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Map<String, String>> addHolidays(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateHolidayRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        int added = setupService.addHolidays(schoolId, user.userId(), request);

        return message(HttpStatus.CREATED, "Holidays added: " + added + ".");
    }


    // REMOVE A HOLIDAY

    @DeleteMapping("/holidays/{holidayId}")
    @PreAuthorize(IS_HR)
    public ResponseEntity<Void> deleteHoliday(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long holidayId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        setupService.deleteHoliday(schoolId, user.userId(), holidayId);

        return ResponseEntity.noContent().build();
    }


    private ResponseEntity<Map<String, String>> message(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
