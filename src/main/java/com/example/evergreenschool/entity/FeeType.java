package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.ChargeFrequency;
import com.example.evergreenschool.domain.FeeRecordStatus;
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

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "fee_types",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_fee_types_school_name",
                        columnNames = {"school_id", "fee_name"}
                )
        }
)
public class FeeType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "fee_name", nullable = false, length = 100)
    private String feeName;

    @Enumerated(EnumType.STRING)
    @Column(name = "charge_frequency", nullable = false, columnDefinition = "varchar(20) not null")
    private ChargeFrequency chargeFrequency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "varchar(20) not null")
    private FeeRecordStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
