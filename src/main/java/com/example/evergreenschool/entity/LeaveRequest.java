package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.LeaveStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "leave_requests",
        indexes = {
                @Index(
                        name = "idx_leave_requests_user_start",
                        columnList = "user_id, start_date"
                ),
                @Index(
                        name = "idx_leave_requests_school_status",
                        columnList = "school_id, status, start_date"
                )
        }
)
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "leave_type_id", nullable = false)
    private Long leaveTypeId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "half_day", nullable = false,
            columnDefinition = "boolean not null")
    private boolean halfDay;

    // Counted by the backend, never taken from the request
    @Column(nullable = false, precision = 4, scale = 1)
    private BigDecimal days;

    @Column(nullable = false, length = 500)
    private String reason;

    // Copied from the leave type, so a later change does not move old requests
    @Column(name = "needs_hr_approval", nullable = false,
            columnDefinition = "boolean not null")
    private boolean needsHrApproval;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private LeaveStatus status;

    // Filled when the manager has approved and HR still has to
    @Column(name = "manager_approved_by")
    private Long managerApprovedBy;

    @Column(name = "manager_approved_at")
    private LocalDateTime managerApprovedAt;

    // The last decision: approved, rejected or cancelled
    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    // HR can apply for an employee
    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
