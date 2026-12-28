package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.StudentFeeStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "student_fees",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_student_fees_period",
                        columnNames = {"student_id", "fee_type_id", "charge_period"}
                )
        }
)
public class StudentFee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "academic_year_id", nullable = false)
    private Long academicYearId;

    @Column(name = "fee_structure_id", nullable = false)
    private Long feeStructureId;

    @Column(name = "fee_type_id", nullable = false)
    private Long feeTypeId;

    // The year label for a YEARLY fee, the year name for a SEMESTER fee
    @Column(name = "charge_period", nullable = false, length = 50)
    private String chargePeriod;

    @Column(name = "structure_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal structureAmount;

    // What this student has to pay, less for a concession
    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    // Sum of fee_payments, changed only together with them
    @Column(name = "paid_amount", nullable = false, columnDefinition = "decimal(12,2) not null default 0")
    private BigDecimal paidAmount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "note", length = 300)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "varchar(20) not null")
    private StudentFeeStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
