package com.example.evergreenschool.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

// A school without a row has Sunday off and a leave year from April to March

@Getter
@Setter
@Entity
@Table(name = "hrms_settings")
public class HrmsSettings {

    // schools.id
    @Id
    @Column(name = "school_id")
    private Long schoolId;

    // "SUNDAY" or "SATURDAY,SUNDAY". Empty means no weekly off.
    @Column(name = "weekly_offs", nullable = false, length = 100)
    private String weeklyOffs;

    // 4 means that the leave year runs from April to March
    @Column(name = "leave_year_start_month", nullable = false,
            columnDefinition = "tinyint not null")
    private Integer leaveYearStartMonth;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
