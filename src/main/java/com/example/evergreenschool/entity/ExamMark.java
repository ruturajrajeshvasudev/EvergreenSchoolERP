package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// The marks of one student in one subject of an exam. No row: nothing was entered yet.

@Getter
@Setter
@Entity
@IdClass(ExamMark.Key.class)
@Table(
        name = "exam_marks",
        indexes = @Index(name = "idx_exam_marks_student", columnList = "student_id")
)
public class ExamMark {

    // exam_subjects.id
    @Id
    @Column(name = "exam_subject_id")
    private Long examSubjectId;

    // students.id
    @Id
    @Column(name = "student_id")
    private Long studentId;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "theory_marks", precision = 6, scale = 2)
    private BigDecimal theoryMarks;

    @Column(name = "theory_absent", nullable = false, columnDefinition = "boolean not null")
    private boolean theoryAbsent;

    @Column(name = "practical_marks", precision = 6, scale = 2)
    private BigDecimal practicalMarks;

    @Column(name = "practical_absent", nullable = false, columnDefinition = "boolean not null")
    private boolean practicalAbsent;

    // The student does not take this subject
    @Column(name = "not_applicable", nullable = false, columnDefinition = "boolean not null")
    private boolean notApplicable;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public record Key(Long examSubjectId, Long studentId) implements Serializable {
    }
}
