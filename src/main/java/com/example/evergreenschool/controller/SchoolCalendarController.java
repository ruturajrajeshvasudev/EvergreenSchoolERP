package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.CalendarItemResponse;
import com.example.evergreenschool.dto.CreateSchoolEventResponse;
import com.example.evergreenschool.dto.SchoolEventRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.SchoolCalendarService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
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

/**
 * Every school has the calendar, without purchasing a module. Everybody of the school may
 * read it. The Super Admin manages the events, and HR the holidays in HrmsSetupController.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/calendar/school/{schoolId}")
public class SchoolCalendarController {

    private static final String IS_SUPER_ADMIN = "hasAnyAuthority('IT_ADMIN', 'SUPER_ADMIN')";

    private final SchoolCalendarService calendarService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET THE HOLIDAYS AND EVENTS OF A PERIOD (THIS MONTH BY DEFAULT)

    @GetMapping
    public ResponseEntity<List<CalendarItemResponse>> getCalendar(
            @PathVariable Long schoolId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(calendarService.getCalendar(schoolId, from, to));
    }


    // GET THE NEXT HOLIDAYS AND EVENTS, FOR THE DASHBOARD

    @GetMapping("/upcoming")
    public ResponseEntity<List<CalendarItemResponse>> getUpcoming(
            @PathVariable Long schoolId,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(calendarService.getUpcoming(schoolId, limit));
    }


    // CREATE EVENT

    @PostMapping("/events")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<CreateSchoolEventResponse> createEvent(
            @PathVariable Long schoolId,
            @Valid @RequestBody SchoolEventRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(calendarService.createEvent(schoolId, user.userId(), request));
    }


    // UPDATE EVENT

    @PutMapping("/events/{eventId}")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> updateEvent(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long eventId,
            @Valid @RequestBody SchoolEventRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        calendarService.updateEvent(schoolId, user.userId(), eventId, request);

        return ResponseEntity.ok(Map.of("message", "Event updated successfully."));
    }


    // DELETE EVENT

    @DeleteMapping("/events/{eventId}")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Void> deleteEvent(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long eventId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        calendarService.deleteEvent(schoolId, user.userId(), eventId);

        return ResponseEntity.noContent().build();
    }
}
