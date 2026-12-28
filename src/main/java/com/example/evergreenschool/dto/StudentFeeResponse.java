package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.StudentFeeStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record StudentFeeResponse(

        Long id,
        Long academicYearId,
        String yearName,
        String chargePeriod,
        Long feeStructureId,
        Long feeTypeId,
        String feeName,
        BigDecimal structureAmount,
        BigDecimal amount,
        BigDecimal paidAmount,
        BigDecimal dueAmount,
        LocalDate dueDate,
        String note,
        StudentFeeStatus status

) {
}
