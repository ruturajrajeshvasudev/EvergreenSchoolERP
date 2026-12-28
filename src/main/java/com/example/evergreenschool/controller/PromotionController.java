package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ApprovePromotionRequest;
import com.example.evergreenschool.dto.ClassPromotionResponse;
import com.example.evergreenschool.dto.PromotionRequest;
import com.example.evergreenschool.dto.PromotionResponse;
import com.example.evergreenschool.dto.PromotionSummaryResponse;
import com.example.evergreenschool.dto.ReturnPromotionRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.ExamActor;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.PromotionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * The class teacher sends the promotion of their own class, and the Super Admin approves it.
 * Only then the students move to the next year. No role needs a module for this: the service
 * checks who the class teacher is, and that the school has purchased STUDENT_MGMT.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/promotions/school/{schoolId}")
public class PromotionController {

    private static final String IS_SUPER_ADMIN = "hasAnyAuthority('IT_ADMIN', 'SUPER_ADMIN')";

    private final PromotionService promotionService;

    private final SchoolAccessGuard schoolAccessGuard;


    // GET EVERY CLASS WITH ITS STATUS (Super Admin). The current year by default.

    @GetMapping("/requests")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<List<PromotionSummaryResponse>> getClasses(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long yearId,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(promotionService.getClasses(schoolId, yearId));
    }


    // GET ONE CLASS WITH ITS STUDENTS (class teacher, Super Admin)

    @GetMapping("/classes/{classId}")
    public ResponseEntity<ClassPromotionResponse> getClass(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(promotionService.getClass(
                schoolId, classId, ExamActor.from(user, login)));
    }


    // SEND THE REQUEST (class teacher). Sending it again corrects it.

    @PutMapping("/classes/{classId}/request")
    public ResponseEntity<PromotionResponse> request(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody PromotionRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(promotionService.request(
                schoolId, classId, ExamActor.from(user, login), request));
    }


    // APPROVE, AND MOVE THE STUDENTS (Super Admin)

    @PostMapping("/classes/{classId}/approve")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<PromotionResponse> approve(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody ApprovePromotionRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(promotionService.approve(
                schoolId, classId, ExamActor.from(user, login), request));
    }


    // SEND THE REQUEST BACK WITH A REASON (Super Admin)

    @PostMapping("/classes/{classId}/return")
    @PreAuthorize(IS_SUPER_ADMIN)
    public ResponseEntity<Map<String, String>> returnRequest(
            @PathVariable Long schoolId,
            @PathVariable @Min(1) Long classId,
            @Valid @RequestBody ReturnPromotionRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            Authentication login) {

        schoolAccessGuard.requireSchool(user, schoolId);

        promotionService.returnRequest(
                schoolId, classId, ExamActor.from(user, login), request);

        return ResponseEntity.ok(Map.of("message", "The request was sent back."));
    }
}
