package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ClassStudentsResponse;
import com.example.evergreenschool.dto.SubmitClassAttendanceRequest;
import com.example.evergreenschool.dto.SubmitClassAttendanceResponse;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.ClassAttendanceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * No role or module opens these APIs, not even the IT admin's. The query itself returns
 * the class only to its class teacher, in the school of their login.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/attendance/classes/{classId}")
public class ClassAttendanceController {

    private final ClassAttendanceService attendanceService;


    // GET THE STUDENTS OF MY CLASS, WITH THE ATTENDANCE OF ONE DAY (TODAY BY DEFAULT)

    @GetMapping("/students")
    public ResponseEntity<ClassStudentsResponse> getStudents(
            @PathVariable @Min(1) Long classId,
            @RequestParam(required = false) LocalDate date,
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(attendanceService.getStudents(user, classId, date));
    }


    // SUBMIT THE ATTENDANCE OF ONE DAY. Submitting again corrects it.

    @PutMapping
    public ResponseEntity<SubmitClassAttendanceResponse> submit(
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody SubmitClassAttendanceRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(attendanceService.submit(user, classId, request));
    }
}
