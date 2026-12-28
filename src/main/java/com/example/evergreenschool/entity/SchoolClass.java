package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.AcademicRecordStatus;
import com.example.evergreenschool.domain.PromotionStatus;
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

// One row per class and section: "Class 5" "A" and "Class 5" "B" are two rows. Every
// other table points to this ID, so it also says which section is meant.

@Getter
@Setter
@Entity
@Table(
        name = "school_classes",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_school_classes_year_section",
                        columnNames = {"academic_year_id", "class_name", "section_key"}
                )
        }
)
public class SchoolClass {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "academic_year_id", nullable = false)
    private Long academicYearId;

    // "Class 5" in a school, "BSc CS Semester 1" in a college
    @Column(name = "class_name", nullable = false, length = 100)
    private String className;

    // Null when the class has only one section
    @Column(name = "section_name", length = 20)
    private String sectionName;

    // Filled by MySQL. A unique key ignores nulls, so it uses '' for "no section".
    @Column(name = "section_key", insertable = false, updatable = false,
            columnDefinition = "varchar(20) generated always as (ifnull(section_name, '')) stored")
    private String sectionKey;

    @Column(length = 50)
    private String room;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    @Column(name = "section_capacity", nullable = false)
    private Integer sectionCapacity;

    // users.id. Null: no class teacher yet.
    @Column(name = "class_teacher_id")
    private Long classTeacherId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private AcademicRecordStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // The promotion to the next year. Null: the class teacher has not sent a request.
    @Enumerated(EnumType.STRING)
    @Column(name = "promotion_status", columnDefinition = "varchar(20)")
    private PromotionStatus promotionStatus;

    // users.id
    @Column(name = "promotion_requested_by")
    private Long promotionRequestedBy;

    @Column(name = "promotion_requested_at")
    private LocalDateTime promotionRequestedAt;

    // users.id of who approved or returned it
    @Column(name = "promotion_decided_by")
    private Long promotionDecidedBy;

    @Column(name = "promotion_decided_at")
    private LocalDateTime promotionDecidedAt;

    // Why it was returned
    @Column(name = "promotion_note", length = 300)
    private String promotionNote;
}
