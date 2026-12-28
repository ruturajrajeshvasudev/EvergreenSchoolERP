package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

// One lesson of a class in the week. The teacher is the one of the subject, so they are
// stored only there.

@Getter
@Setter
@Entity
@Table(
        name = "timetable_slots",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_timetable_slots_class_day_period",
                columnNames = {"class_id", "day_of_week", "period_id"}
        ),
        indexes = {
                @Index(name = "idx_timetable_slots_period_day",
                        columnList = "period_id, day_of_week"),
                @Index(name = "idx_timetable_slots_subject", columnList = "subject_id")
        }
)
public class TimetableSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    // The class of the subject. Stored again for the unique key.
    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, columnDefinition = "varchar(10) not null")
    private DayOfWeek dayOfWeek;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    // Only for a lesson in another room, such as a lab. Null: the room of the class.
    @Column(length = 50)
    private String room;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
