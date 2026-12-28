package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.ExamClassStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

// One class that takes an exam, with its lock

@Getter
@Setter
@Entity
@IdClass(ExamClass.Key.class)
@Table(
        name = "exam_classes",
        indexes = @Index(name = "idx_exam_classes_class", columnList = "class_id")
)
public class ExamClass {

    @Id
    @Column(name = "exam_id")
    private Long examId;

    // school_classes.id
    @Id
    @Column(name = "class_id")
    private Long classId;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private ExamClassStatus status;

    // Who was in the class when it was locked, for example [101, 102, 103]. The result stays
    // with this class when a student moves or leaves. Null: it was never locked.
    @Column(name = "student_ids", columnDefinition = "json")
    private String studentIds;

    @Column(name = "locked_by")
    private Long lockedBy;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    @Column(name = "reopened_by")
    private Long reopenedBy;

    @Column(name = "reopened_at")
    private LocalDateTime reopenedAt;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public record Key(Long examId, Long classId) implements Serializable {
    }
}
