package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// A grade goes from its lowest percentage up to the next grade

@Getter
@Setter
@Entity
@Table(
        name = "grade_ranges",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_grade_ranges_year_name",
                        columnNames = {"academic_year_id", "grade_name"}
                ),
                @UniqueConstraint(
                        name = "uk_grade_ranges_year_percentage",
                        columnNames = {"academic_year_id", "min_percentage"}
                )
        }
)
public class GradeRange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "academic_year_id", nullable = false)
    private Long academicYearId;

    @Column(name = "grade_name", nullable = false, length = 10)
    private String gradeName;

    @Column(name = "min_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal minPercentage;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
