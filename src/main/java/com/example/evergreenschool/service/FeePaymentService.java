package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.CreateFeePaymentRequest;
import com.example.evergreenschool.dto.CreateFeePaymentResponse;
import com.example.evergreenschool.dto.FeeReceiptResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;

public interface FeePaymentService {

    CreateFeePaymentResponse recordPayment(
            Long schoolId, Long userId, CreateFeePaymentRequest request);

    Page<FeeReceiptResponse> getReceipts(
            Long schoolId, Long studentId, LocalDate fromDate, LocalDate toDate, Pageable pageable);
}
