package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ClassResultsResponse;
import com.example.evergreenschool.dto.ExamClassResponse;
import com.example.evergreenschool.dto.ExamMarksResponse;
import com.example.evergreenschool.dto.ReportCardResponse;
import com.example.evergreenschool.dto.SaveExamMarksRequest;
import com.example.evergreenschool.dto.SaveExamMarksResponse;
import com.example.evergreenschool.dto.SetExamSubjectsRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.ExamMarkService;
import com.example.evergreenschool.service.ExamResultService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * The teachers' side of the exams. The class teacher sets the maximum marks, enters every
 * subject and locks the class. A subject teacher enters only their own subject. No role
 * needs the module: the services check who teaches what. See ExamAccess.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/exams/school/{schoolId}/{examId}")
@PreAuthorize(ExamController.HAS_EXAMINATION)
public class ExamMarkController {

    private final ExamMarkService markService;

    private final ExamResultService resultService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET ONE CLASS WITH ITS SUBJECTS. A subject teacher gets only their own.

    @GetMapping("/classes/{classId}")
    public ResponseEntity<ExamClassResponse> getClass(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(markService.getClass(
                schoolId, examId, classId, ExamActor.from(user, login)));
    }


    // SET WHAT EVERY SUBJECT IS OUT OF (class teacher)

    @PutMapping("/classes/{classId}/subjects")
    public ResponseEntity<Map<String, String>> setSubjects(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @RequestParam(defaultValue = "false") boolean removeMarks,
            @Valid @RequestBody SetExamSubjectsRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        markService.setSubjects(schoolId, examId, classId,
                ExamActor.from(user, login), request, removeMarks);

        return ResponseEntity.ok(Map.of("message", "Subjects saved successfully."));
    }


    // GET THE STUDENTS WITH THEIR MARKS IN ONE SUBJECT (class teacher, subject teacher)

    @GetMapping("/classes/{classId}/subjects/{subjectId}/marks")
    public ResponseEntity<ExamMarksResponse> getMarks(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @PathVariable @Min(1) Long subjectId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(markService.getMarks(
                schoolId, examId, classId, subjectId, ExamActor.from(user, login)));
    }


    // SAVE THE MARKS OF ONE SUBJECT (class teacher, subject teacher)

    @PutMapping("/classes/{classId}/subjects/{subjectId}/marks")
    public ResponseEntity<SaveExamMarksResponse> saveMarks(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @PathVariable @Min(1) Long subjectId,
            @Valid @RequestBody SaveExamMarksRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(markService.saveMarks(
                schoolId, examId, classId, subjectId, ExamActor.from(user, login), request));
    }


    // LOCK ALL MARKS OF THE CLASS (class teacher)

    @PostMapping("/classes/{classId}/lock")
    public ResponseEntity<Map<String, String>> lockClass(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        markService.lockClass(schoolId, examId, classId, ExamActor.from(user, login));

        return ResponseEntity.ok(Map.of(
                "message", "Marks locked successfully. The report cards are ready."));
    }


    // GET THE REPORT CARDS OF THE WHOLE CLASS (class teacher, after the lock)

    @GetMapping("/classes/{classId}/results")
    public ResponseEntity<ClassResultsResponse> getClassResults(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(resultService.getClassResults(
                schoolId, examId, classId, ExamActor.from(user, login)));
    }


    // GET THE REPORT CARD OF ONE STUDENT (class teacher, after the lock)

    @GetMapping("/students/{studentId}/report-card")
    public ResponseEntity<ReportCardResponse> getReportCard(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long examId,
            @PathVariable @Min(1) Long studentId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(resultService.getReportCard(
                schoolId, examId, studentId, ExamActor.from(user, login)));
    }
}
