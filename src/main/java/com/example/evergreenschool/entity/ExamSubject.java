package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// What one subject of a class is out of in one exam. A subject without theory or without
// practical has null there.

@Getter
@Setter
@Entity
@Table(
        name = "exam_subjects",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_exam_subjects_exam_subject",
                columnNames = {"exam_id", "subject_id"}
        ),
        indexes = @Index(
                name = "idx_exam_subjects_exam_class", columnList = "exam_id, class_id")
)
public class ExamSubject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    // The class of the subject. Stored again to find all subjects of a class.
    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "theory_max_marks", precision = 6, scale = 2)
    private BigDecimal theoryMaxMarks;

    @Column(name = "theory_passing_marks", precision = 6, scale = 2)
    private BigDecimal theoryPassingMarks;

    @Column(name = "practical_max_marks", precision = 6, scale = 2)
    private BigDecimal practicalMaxMarks;

    @Column(name = "practical_passing_marks", precision = 6, scale = 2)
    private BigDecimal practicalPassingMarks;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
