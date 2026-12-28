package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.CreateFeePaymentRequest;
import com.example.evergreenschool.dto.CreateFeePaymentResponse;
import com.example.evergreenschool.dto.FeeReceiptResponse;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.FeePaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/fees/school/{schoolId}/payments")
@PreAuthorize("hasAnyAuthority('IT_ADMIN', 'MODULE:FEE_MGMT')")
public class FeePaymentController {

    private final FeePaymentService feePaymentService;

    private final SchoolAccessGuard schoolAccessGuard;


    // RECORD A PAYMENT

    @PostMapping
    public ResponseEntity<CreateFeePaymentResponse> recordPayment(
            @PathVariable Long schoolId,
            @Valid @RequestBody CreateFeePaymentRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(feePaymentService.recordPayment(schoolId, user.userId(), request));
    }


    // GET RECEIPTS, PAGE BY PAGE

    @GetMapping
    public ResponseEntity<Page<FeeReceiptResponse>> getReceipts(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @Min(1) Long studentId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {

        schoolAccessGuard.requireSchool(user, schoolId);

        return ResponseEntity.ok(feePaymentService.getReceipts(
                schoolId, studentId, fromDate, toDate, PageRequest.of(page, size)));
    }
}
