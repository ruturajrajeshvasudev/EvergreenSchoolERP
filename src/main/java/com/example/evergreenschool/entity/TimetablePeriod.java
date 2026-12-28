package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.PeriodType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.LocalTime;

// One period or break of the school day, the same for every class and day. When the
// school starts and ends is in academic_years.

@Getter
@Setter
@Entity
@Table(
        name = "timetable_periods",
        indexes = @Index(
                name = "idx_timetable_periods_year",
                columnList = "academic_year_id"
        )
)
public class TimetablePeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "academic_year_id", nullable = false)
    private Long academicYearId;

    @Enumerated(EnumType.STRING)
    @Column(name = "period_type", nullable = false, columnDefinition = "varchar(20) not null")
    private PeriodType periodType;

    // "Period 1", "Lunch break"
    @Column(name = "period_name", nullable = false, length = 50)
    private String periodName;

    @Column(name = "start_time", nullable = false, columnDefinition = "time not null")
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false, columnDefinition = "time not null")
    private LocalTime endTime;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
