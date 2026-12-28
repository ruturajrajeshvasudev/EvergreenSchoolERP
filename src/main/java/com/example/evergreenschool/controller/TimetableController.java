package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.AddTimetableSlotsRequest;
import com.example.evergreenschool.dto.ClassTimetableResponse;
import com.example.evergreenschool.dto.SchoolTimingRequest;
import com.example.evergreenschool.dto.SchoolTimingResponse;
import com.example.evergreenschool.dto.TeacherTimetableResponse;
import com.example.evergreenschool.dto.TimetableSlotRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.SchoolTimingService;
import com.example.evergreenschool.service.TimetableService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * For schools that have purchased TIMETABLE_MGMT. Everybody of the school may read. The
 * Super Admin sets the school timings and changes every timetable, and a class teacher only
 * that of their own class. No role needs the module.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/timetable/school/{schoolId}")
@PreAuthorize(TimetableController.HAS_TIMETABLE)
public class TimetableController {

    static final String HAS_TIMETABLE =
            "hasAnyAuthority('IT_ADMIN', 'SCHOOL_HAS:TIMETABLE_MGMT')";

    // An annotation on a method replaces the one on the class, so it has both rules
    private static final String IS_SUPER_ADMIN =
            HAS_TIMETABLE + " and hasAnyAuthority('IT_ADMIN', 'SUPER_ADMIN')";

    private final SchoolTimingService timingService;

    private final TimetableService timetableService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET THE SCHOOL TIMINGS OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping("/timings")
    public ResponseEntity<SchoolTimingResponse> getTimings(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(timingService.getTiming(schoolId, yearId));
    }


    // SET THE SCHOOL TIMINGS

    @PostMapping("/timings")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> createTimings(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @Valid @RequestBody SchoolTimingRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        timingService.createTiming(schoolId, yearId, user.userId(), request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "School timings saved successfully."));
    }


    // UPDATE THE SCHOOL TIMINGS

    @PutMapping("/timings")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> updateTimings(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @RequestParam(defaultValue = "false") boolean removeLessons,
            @Valid @RequestBody SchoolTimingRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        timingService.updateTiming(schoolId, yearId, user.userId(), request, removeLessons);

        return ResponseEntity.ok(Map.of("message", "School timings updated successfully."));
    }


    // GET THE TIMETABLE OF A CLASS

    @GetMapping("/classes/{classId}")
    public ResponseEntity<ClassTimetableResponse> getClassTimetable(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(timetableService.getClassTimetable(
                schoolId, classId, user.userId(), editsEveryClass(login)));
    }


    // GET THE TIMETABLE OF A TEACHER, FOR ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping("/teachers/{teacherId}")
    public ResponseEntity<TeacherTimetableResponse> getTeacherTimetable(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long teacherId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                timetableService.getTeacherTimetable(schoolId, teacherId, yearId));
    }


    // ADD ONE OR MORE LESSONS TO THE TIMETABLE OF A CLASS

    @PostMapping("/classes/{classId}/slots")
    public ResponseEntity<Map<String, String>> addSlots(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody AddTimetableSlotsRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        timetableService.addSlots(
                schoolId, classId, user.userId(), editsEveryClass(login), request.slots());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "Timetable saved successfully."));
    }


    // CHANGE ONE LESSON

    @PutMapping("/classes/{classId}/slots/{slotId}")
    public ResponseEntity<Map<String, String>> updateSlot(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @PathVariable @Min(1) Long slotId,
            @Valid @RequestBody TimetableSlotRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        timetableService.updateSlot(
                schoolId, classId, slotId, user.userId(), editsEveryClass(login), request);

        return ResponseEntity.ok(Map.of("message", "Timetable updated successfully."));
    }


    // REMOVE ONE LESSON

    @DeleteMapping("/classes/{classId}/slots/{slotId}")
    public ResponseEntity<Void> deleteSlot(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @PathVariable @Min(1) Long slotId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        timetableService.deleteSlot(
                schoolId, classId, slotId, user.userId(), editsEveryClass(login));

        return ResponseEntity.noContent().build();
    }


    private static boolean editsEveryClass(Authentication login) {

        return login.getAuthorities().stream()
                .anyMatch(authority -> "SUPER_ADMIN".equals(authority.getAuthority())
                        || "IT_ADMIN".equals(authority.getAuthority()));
    }
}
