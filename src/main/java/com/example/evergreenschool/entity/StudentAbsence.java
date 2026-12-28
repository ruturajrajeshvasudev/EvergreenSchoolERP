package com.example.evergreenschool.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

// One row per absent student and day. Present students have no row: see ClassAttendance.

@Getter
@Setter
@Entity
@IdClass(StudentAbsence.Key.class)
@Table(
        name = "student_absences",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_student_absences_student_date",
                        columnNames = {"student_id", "attendance_date"}
                )
        },
        indexes = {
                @Index(
                        name = "idx_student_absences_school_date",
                        columnList = "school_id, attendance_date"
                )
        }
)
public class StudentAbsence {

    // school_classes.id
    @Id
    @Column(name = "class_id")
    private Long classId;

    @Id
    @Column(name = "attendance_date")
    private LocalDate attendanceDate;

    // students.id
    @Id
    @Column(name = "student_id")
    private Long studentId;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public record Key(Long classId, LocalDate attendanceDate, Long studentId)
            implements Serializable {
    }
}
