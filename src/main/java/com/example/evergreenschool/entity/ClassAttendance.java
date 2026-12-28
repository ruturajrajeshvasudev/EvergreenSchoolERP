package com.example.evergreenschool.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

// One row per class and section and day: the attendance was taken. Without a row nobody
// has marked that day, so nobody is present or absent.

@Getter
@Setter
@Entity
@IdClass(ClassAttendance.Key.class)
@Table(
        name = "class_attendance",
        indexes = {
                @Index(
                        name = "idx_class_attendance_school_date",
                        columnList = "school_id, attendance_date"
                )
        }
)
public class ClassAttendance {

    // school_classes.id
    @Id
    @Column(name = "class_id")
    private Long classId;

    @Id
    @Column(name = "attendance_date")
    private LocalDate attendanceDate;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    // The students.id of everybody who was in the class that day, such as [101, 102]. Who
    // is in this list and not in student_absences was present. Somebody who joined the
    // class later is not in it, so that day never counts for them.
    @Column(name = "student_ids", nullable = false, columnDefinition = "json not null")
    private String studentIds;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public record Key(Long classId, LocalDate attendanceDate) implements Serializable {
    }
}
