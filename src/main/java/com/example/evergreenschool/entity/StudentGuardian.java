package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.GuardianRelationship;
import com.example.evergreenschool.domain.StudentRecordStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "student_guardians",
        indexes = {
                @Index(
                        name = "idx_student_guardians_student",
                        columnList = "student_id"
                )
        }
)
public class StudentGuardian {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "guardian_name", nullable = false, length = 150)
    private String guardianName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private GuardianRelationship relationship;

    @Column(nullable = false, length = 20)
    private String mobile;

    @Column(length = 150)
    private String email;

    @Column(length = 100)
    private String occupation;

    @Column(name = "is_primary_contact", nullable = false, columnDefinition = "boolean not null")
    private boolean primaryContact;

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
}
