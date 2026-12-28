package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.StudentFeeStatus;
import com.example.evergreenschool.dto.CreateFeePaymentRequest;
import com.example.evergreenschool.dto.CreateFeePaymentResponse;
import com.example.evergreenschool.dto.FeePaymentItemRequest;
import com.example.evergreenschool.dto.FeeReceiptResponse;
import com.example.evergreenschool.repository.FeePaymentRepository;
import com.example.evergreenschool.repository.StudentFeeRepository;
import com.example.evergreenschool.repository.projection.FeeReceiptProjection;
import com.example.evergreenschool.repository.projection.StudentFeeStateProjection;
import com.example.evergreenschool.service.FeePaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeePaymentServiceImpl implements FeePaymentService {

    private final FeePaymentRepository paymentRepository;
    private final StudentFeeRepository studentFeeRepository;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // RECORD A PAYMENT: one receipt, all fees or none

    // READ_COMMITTED: a payment that had to wait then sees the newest balance

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CreateFeePaymentResponse recordPayment(
            Long schoolId, Long userId, CreateFeePaymentRequest request) {

        // Always in the same order, so that two payments cannot lock each other out
        List<FeePaymentItemRequest> items = request.items().stream()
                .sorted(Comparator.comparing(FeePaymentItemRequest::studentFeeId))
                .toList();

        Set<Long> feeIds = items.stream()
                .map(FeePaymentItemRequest::studentFeeId)
                .collect(Collectors.toSet());

        if (feeIds.size() < items.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The same fee is in the list more than once.");
        }

        String json = jsonMapper.writeValueAsString(items);

        if (studentFeeRepository.addPayment(
                schoolId, request.studentId(), json, userId) < items.size()) {
            throw paymentRefused(schoolId, request.studentId(), feeIds);
        }

        paymentRepository.takeReceiptNumber(schoolId);
        Long receiptNumber = paymentRepository.findReceiptNumber(schoolId);

        int saved = paymentRepository.create(
                schoolId, receiptNumber, request.paymentDate(), request.paymentMode().name(),
                AcademicErrors.cleanToNull(request.referenceNumber()), json, userId);

        if (saved < items.size()) {
            throw errors.conflict("No current academic year is set for this school.");
        }

        log.info("Fee payment recorded. schoolId={}, studentId={}, receipt={}, by={}",
                schoolId, request.studentId(), receiptNumber, userId);

        return new CreateFeePaymentResponse(
                receiptNumber,
                items.stream()
                        .map(FeePaymentItemRequest::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                "Payment recorded successfully."
        );
    }

    private ResponseStatusException paymentRefused(
            Long schoolId, Long studentId, Set<Long> feeIds) {

        List<StudentFeeStateProjection> fees =
                studentFeeRepository.findStates(schoolId, studentId, feeIds);

        if (fees.size() < feeIds.size()) {
            return errors.notFound("One or more fees of this student were not found.");
        }

        return errors.conflict(
                fees.stream().anyMatch(fee -> fee.getStatus() == StudentFeeStatus.CANCELLED)
                        ? "One or more of these fees are cancelled."
                        : "The payment is more than the balance of a fee.");
    }


    // RECEIPTS

    @Override
    public Page<FeeReceiptResponse> getReceipts(
            Long schoolId, Long studentId, LocalDate fromDate, LocalDate toDate, Pageable pageable) {

        Page<FeeReceiptProjection> receipts = paymentRepository.findReceipts(
                schoolId, studentId, fromDate, toDate, pageable);


        return receipts.map(receipt -> new FeeReceiptResponse(
                receipt.getReceiptNumber(),
                receipt.getStudentId(),
                receipt.getAdmissionNumber(),
                receipt.getFirstName(),
                receipt.getMiddleName(),
                receipt.getLastName(),
                receipt.getAmount(),
                receipt.getFeeNames(),
                receipt.getPaymentDate(),
                receipt.getPaymentMode(),
                receipt.getReferenceNumber()
        ));
    }
}
