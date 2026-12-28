package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StudentStatus;

import java.math.BigDecimal;

public record StudentDuesResponse(

        Long studentId,
        String admissionNumber,
        String firstName,
        String middleName,
        String lastName,
        StudentStatus status,
        Long classId,
        String className,
        String sectionName,
        // Fees of the selected academic year
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal dueAmount,
        // Unpaid fees of earlier years
        BigDecimal previousDues

) {
}
