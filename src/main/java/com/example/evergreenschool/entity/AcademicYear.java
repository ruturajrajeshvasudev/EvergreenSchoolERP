package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.AcademicYearStatus;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Getter
@Setter
@Entity
@Table(
        name = "academic_years",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_academic_years_school_name",
                        columnNames = {"school_id", "year_name"}
                ),
                @UniqueConstraint(
                        name = "uk_academic_years_current",
                        columnNames = {"current_school_id"}
                )
        }
)
public class AcademicYear {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    // "2026-2027" in a school, "2026-27 Odd Semester" in a college
    @Column(name = "year_name", nullable = false, length = 50)
    private String yearName;

    // Both semesters of a college year have the same label, such as "2026-27", so
    // that yearly fees and results can combine them. A school year has its own.
    @Column(name = "year_label", nullable = false, length = 20)
    private String yearLabel;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    // When the school day starts and ends. Null until the Super Admin sets the school
    // timings, whose periods are in timetable_periods.
    @Column(name = "school_start_time", columnDefinition = "time")
    private LocalTime schoolStartTime;

    @Column(name = "school_end_time", columnDefinition = "time")
    private LocalTime schoolEndTime;

    // Filled by MySQL only for the CURRENT year. Being unique, it stops a second one.
    @Column(name = "current_school_id", insertable = false, updatable = false,
            columnDefinition = "bigint generated always as "
                    + "(if(status = 'CURRENT', school_id, null)) stored")
    private Long currentSchoolId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private AcademicYearStatus status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
