package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "role_module_mapping",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_role_module_mapping_role_module",
                columnNames = {"role_id", "school_module_mapping_id"}
        )
)
public class RoleModuleMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "school_module_mapping_id",
            nullable = false)
    private Long schoolModuleMappingId;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "modified_by")
    private Long modifiedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}