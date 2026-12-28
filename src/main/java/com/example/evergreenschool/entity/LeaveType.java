package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.LeaveTypeStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "leave_types",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_leave_types_school_name",
                        columnNames = {"school_id", "type_name"}
                )
        }
)
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "type_name", nullable = false, length = 100)
    private String typeName;

    // Null means no limit, for example unpaid leave
    @Column(name = "days_per_year", precision = 4, scale = 1)
    private BigDecimal daysPerYear;

    // True for maternity and similar leave: HR approves after the manager
    @Column(name = "needs_hr_approval", nullable = false,
            columnDefinition = "boolean not null")
    private boolean needsHrApproval;

    // True for maternity: weekly offs and holidays inside the leave are counted too
    @Column(name = "long_leave", nullable = false,
            columnDefinition = "boolean not null")
    private boolean longLeave;

    @Column(nullable = false, columnDefinition = "boolean not null")
    private boolean paid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private LeaveTypeStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
