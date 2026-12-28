package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.CreateExamRequest;
import com.example.evergreenschool.dto.CreateExamResponse;
import com.example.evergreenschool.dto.ExamProgressResponse;
import com.example.evergreenschool.dto.ExamSummaryResponse;
import com.example.evergreenschool.dto.GradesResponse;
import com.example.evergreenschool.dto.SetGradesRequest;
import com.example.evergreenschool.dto.UpdateExamRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.ExamGradeService;
import com.example.evergreenschool.service.ExamService;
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

import java.util.List;
import java.util.Map;

/**
 * The Super Admin's side of the exams, for schools that have purchased EXAMINATION. Only the
 * list and the grades are open to everybody of the school: a teacher gets the exams of their
 * own classes and subjects.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/exams/school/{schoolId}")
@PreAuthorize(ExamController.HAS_EXAMINATION)
public class ExamController {

    static final String HAS_EXAMINATION =
            "hasAnyAuthority('IT_ADMIN', 'SCHOOL_HAS:EXAMINATION')";

    // An annotation on a method replaces the one on the class, so it has both rules
    private static final String IS_SUPER_ADMIN =
            HAS_EXAMINATION + " and hasAnyAuthority('IT_ADMIN', 'SUPER_ADMIN')";

    private final ExamService examService;

    private final ExamGradeService gradeService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET THE EXAMS OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping
    public ResponseEntity<List<ExamSummaryResponse>> getExams(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(
                examService.getExams(schoolId, yearId, ExamActor.from(user, login)));
    }


    // CREATE EXAM. The teachers do not see it yet.

    @PostMapping
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<CreateExamResponse> createExam(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateExamRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(examService.createExam(schoolId, user.userId(), request));
    }


    // GET ONE EXAM WITH THE PROGRESS OF EVERY CLASS

    @GetMapping("/{examId}")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<ExamProgressResponse> getExam(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(examService.getExam(schoolId, examId));
    }


    // UPDATE EXAM

    @PutMapping("/{examId}")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> updateExam(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @Valid @RequestBody UpdateExamRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        examService.updateExam(schoolId, user.userId(), examId, request);

        return ResponseEntity.ok(Map.of("message", "Exam updated successfully."));
    }


    // DELETE EXAM

    @DeleteMapping("/{examId}")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Void> deleteExam(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        examService.deleteExam(schoolId, user.userId(), examId);

        return ResponseEntity.noContent().build();
    }


    // OPEN EXAM FOR THE TEACHERS

    @PostMapping("/{examId}/open")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> openExam(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        examService.openExam(schoolId, user.userId(), examId);

        return ResponseEntity.ok(Map.of("message", "The exam is open for the teachers."));
    }


    // OPEN A LOCKED CLASS AGAIN

    @PostMapping("/{examId}/classes/{classId}/reopen")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> reopenClass(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        examService.reopenClass(schoolId, user.userId(), examId, classId);

        return ResponseEntity.ok(Map.of("message", "The marks can be changed again."));
    }


    // GET THE GRADES OF ONE YEAR (THE CURRENT ONE BY DEFAULT)

    @GetMapping("/grades")
    public ResponseEntity<GradesResponse> getGrades(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(gradeService.getGrades(schoolId, yearId));
    }


    // SET THE GRADES

    @PutMapping("/grades")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> setGrades(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @RequestParam(defaultValue = "false") boolean changeLockedResults,
            @Valid @RequestBody SetGradesRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        gradeService.setGrades(schoolId, yearId, user.userId(), request, changeLockedResults);

        return ResponseEntity.ok(Map.of("message", "Grades saved successfully."));
    }
}
