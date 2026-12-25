package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolRole;
import com.example.evergreenschool.repository.projection.SchoolRoleProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SchoolRoleRepository
        extends Repository<SchoolRole, Long> {

    // Fetch all roles belonging to a school

    @Query(value = """
            SELECT
                id,
                school_id AS schoolId,
                role_name AS roleName,
                status
            FROM school_roles
            WHERE school_id = :schoolId
            ORDER BY role_name
            """, nativeQuery = true)
    List<SchoolRoleProjection> findAllBySchoolId(
            @Param("schoolId") String schoolId
    );


    // Fetch a particular role

    @Query(value = """
            SELECT
                id,
                school_id AS schoolId,
                role_name AS roleName,
                status
            FROM school_roles
            WHERE id = :roleId
                AND school_id = :schoolId
            """, nativeQuery = true)
    Optional<SchoolRoleProjection> findRoleById(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId
    );


    // Create a new role

    @Modifying
    @Query(value = """
            INSERT INTO school_roles (
                school_id,
                role_name,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            VALUES (
                :schoolId,
                :roleName,
                'ACTIVE',
                :createdBy,
                CURRENT_TIMESTAMP(6),
                :createdBy,
                CURRENT_TIMESTAMP(6)
            )
            """, nativeQuery = true)
    int createRole(
            @Param("schoolId") String schoolId,
            @Param("roleName") String roleName,
            @Param("createdBy") Long createdBy
    );


    // Update only role name, status and audit fields

    @Modifying
    @Query(value = """
            UPDATE school_roles
            SET
                role_name = :roleName,
                status = :status,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :roleId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int updateRole(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId,
            @Param("roleName") String roleName,
            @Param("status") String status,
            @Param("modifiedBy") Long modifiedBy
    );

    @Query(value = """
            SELECT COUNT(*)
            FROM school_roles
            WHERE id = :roleId
                AND school_id = :schoolId
            """, nativeQuery = true)
    long countRole(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId
    );
}