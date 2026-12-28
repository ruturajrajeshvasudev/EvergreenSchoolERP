package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "school_events",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_school_events_school_date_heading",
                        columnNames = {"school_id", "start_date", "heading"}
                )
        }
)
public class SchoolEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "heading", nullable = false, length = 150)
    private String heading;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    // The same as the start date for an event of one day
    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
