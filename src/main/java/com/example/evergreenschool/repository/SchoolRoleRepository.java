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
                status,
                (
                    SELECT COUNT(*)
                    FROM users u
                    INNER JOIN user_role_mapping urm
                        ON urm.user_id = u.id
                        AND urm.role_id = school_roles.id
                        AND urm.status = 'ACTIVE'
                    WHERE u.school_id = school_roles.school_id
                        AND u.status <> 'DELETED'
                ) AS userCount
            FROM school_roles
            WHERE school_id = :schoolId
            ORDER BY role_name
            """, nativeQuery = true)
    List<SchoolRoleProjection> findAllBySchoolId(
            @Param("schoolId") Long schoolId
    );


    // Fetch a particular role

    @Query(value = """
            SELECT
                id,
                school_id AS schoolId,
                role_name AS roleName,
                status,
                (
                    SELECT COUNT(*)
                    FROM users u
                    INNER JOIN user_role_mapping urm
                        ON urm.user_id = u.id
                        AND urm.role_id = school_roles.id
                        AND urm.status = 'ACTIVE'
                    WHERE u.school_id = school_roles.school_id
                        AND u.status <> 'DELETED'
                ) AS userCount
            FROM school_roles
            WHERE id = :roleId
                AND school_id = :schoolId
            """, nativeQuery = true)
    Optional<SchoolRoleProjection> findRoleById(
            @Param("roleId") Long roleId,
            @Param("schoolId") Long schoolId
    );


    // Nobody can be given the role until the transaction ends

    @Query(value = """
            SELECT id
            FROM school_roles
            WHERE id = :roleId
                AND school_id = :schoolId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<Long> lockRole(
            @Param("roleId") Long roleId,
            @Param("schoolId") Long schoolId
    );


    // Find which school a role belongs to

    @Query(value = """
            SELECT school_id
            FROM school_roles
            WHERE id = :roleId
            """, nativeQuery = true)
    Optional<Long> findSchoolIdByRoleId(
            @Param("roleId") Long roleId
    );


    // Create a new role. Inserts nothing if the school does not exist, or if it
    // has no Super Admin role yet and this is another role.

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
            SELECT
                s.id,
                :roleName,
                'ACTIVE',
                :createdBy,
                CURRENT_TIMESTAMP(6),
                :createdBy,
                CURRENT_TIMESTAMP(6)
            FROM schools s
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
                AND (
                    :superAdmin
                    OR EXISTS(
                        SELECT 1
                        FROM school_roles fixed_role
                        WHERE fixed_role.school_id = s.id
                            AND fixed_role.role_name = 'Super Admin'
                    )
                )
            """, nativeQuery = true)
    int createRole(
            @Param("schoolId") Long schoolId,
            @Param("roleName") String roleName,
            @Param("superAdmin") boolean superAdmin,
            @Param("createdBy") Long createdBy
    );


    // Update only role name, status and audit fields. Never the Super Admin role.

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
                AND role_name <> 'Super Admin'
            """, nativeQuery = true)
    int updateRole(
            @Param("roleId") Long roleId,
            @Param("schoolId") Long schoolId,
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
            @Param("schoolId") Long schoolId
    );
}