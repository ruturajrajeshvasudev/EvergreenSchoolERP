package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.AttendanceMark;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

// Approved leave is not copied here. It is read from leave_requests.

@Getter
@Setter
@Entity
@Table(
        name = "staff_attendance",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_staff_attendance_user_date",
                        columnNames = {"user_id", "attendance_date"}
                )
        }
)
public class StaffAttendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "attendance_date", nullable = false)
    private LocalDate attendanceDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private AttendanceMark status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
