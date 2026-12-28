package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.AcademicOptionsResponse;
import com.example.evergreenschool.dto.AcademicSummaryResponse;
import com.example.evergreenschool.dto.AcademicYearResponse;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.AcademicYearService;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Academic years are read only here. They are added and changed by hand with
// db/migrations/003_academic_management.sql.

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/academics/school/{schoolId}")
public class AcademicYearController {

    private static final String CAN_MANAGE_ACADEMICS =
            "hasAnyAuthority('IT_ADMIN', 'MODULE:ACADEMIC_MGMT')";

    // Other modules need the year and class dropdowns too
    private static final String CAN_READ_OPTIONS =
            "hasAnyAuthority('IT_ADMIN', 'MODULE:ACADEMIC_MGMT', 'MODULE:STUDENT_MGMT', "
                    + "'MODULE:ATTENDANCE', 'MODULE:FEE_MGMT')";

    private final AcademicYearService academicYearService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET ALL ACADEMIC YEARS

    @GetMapping("/years")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<List<AcademicYearResponse>> getYears(
            @PathVariable Long schoolId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(academicYearService.getYears(schoolId));
    }


    // GET THE COUNTS OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping("/summary")
    @PreAuthorize(CAN_MANAGE_ACADEMICS)
    public ResponseEntity<AcademicSummaryResponse> getSummary(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(academicYearService.getSummary(schoolId, yearId));
    }


    // GET THE YEARS, AND THE CLASSES OF ONE YEAR, FOR DROPDOWNS

    @GetMapping("/options")
    @PreAuthorize(CAN_READ_OPTIONS)
    public ResponseEntity<AcademicOptionsResponse> getOptions(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(academicYearService.getOptions(schoolId, yearId));
    }
}
