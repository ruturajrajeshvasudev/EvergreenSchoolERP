package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
        name = "school_module_mapping",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_school_module_mapping_school_module",
                columnNames = {"school_id", "module_id"}
        )
)
public class SchoolModuleMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // schools.id
    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "module_id", nullable = false)
    private Long moduleId;

    @Column(nullable = false, length = 20)
    private String status;
}