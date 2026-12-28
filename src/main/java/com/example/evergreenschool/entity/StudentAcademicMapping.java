package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.PromotionDecision;
import com.example.evergreenschool.domain.StudentRecordStatus;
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
        name = "student_academic_mapping",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_student_academic_mapping_year",
                        columnNames = {"student_id", "academic_year_id"}
                ),
                @UniqueConstraint(
                        name = "uk_student_academic_mapping_roll",
                        columnNames = {"class_id", "roll_number"}
                )
        }
)
public class StudentAcademicMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "academic_year_id", nullable = false)
    private Long academicYearId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "roll_number", length = 20)
    private String rollNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null default 'ACTIVE'")
    private StudentRecordStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // What happens to the student after this year. Null: not decided.
    @Enumerated(EnumType.STRING)
    @Column(name = "promotion_decision", columnDefinition = "varchar(20)")
    private PromotionDecision promotionDecision;

    // The class of the next year, for PROMOTE and REPEAT
    @Column(name = "next_class_id")
    private Long nextClassId;
}
