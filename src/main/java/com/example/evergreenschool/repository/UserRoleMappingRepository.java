package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.UserRoleMapping;
import com.example.evergreenschool.repository.projection.AssignableRoleProjection;
import com.example.evergreenschool.repository.projection.UserRoleProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface UserRoleMappingRepository
        extends Repository<UserRoleMapping, Long> {

    // Roles held by one user

    @Query(value = """
            SELECT
                r.id,
                r.role_name AS roleName,
                r.status
            FROM user_role_mapping urm
            INNER JOIN school_roles r
                ON r.id = urm.role_id
            WHERE urm.user_id = :userId
                AND urm.status = 'ACTIVE'
            ORDER BY r.role_name
            """, nativeQuery = true)
    List<UserRoleProjection> findActiveRoles(@Param("userId") Long userId);


    // The requested roles this user may be given: active roles of the school,
    // plus roles the user already holds even if they were switched off since.
    // FOR SHARE keeps them from being switched off meanwhile.

    @Query(value = """
            SELECT
                r.id,
                r.role_name AS roleName,
                r.status,
                urm.id AS mappingId
            FROM school_roles r
            LEFT JOIN user_role_mapping urm
                ON urm.role_id = r.id
                AND urm.user_id = :userId
                AND urm.status = 'ACTIVE'
            WHERE r.school_id = :schoolId
                AND r.id IN (:roleIds)
                AND (r.status = 'ACTIVE' OR urm.id IS NOT NULL)
            ORDER BY r.role_name
            FOR SHARE OF r
            """, nativeQuery = true)
    List<AssignableRoleProjection> findAssignableRoles(
            @Param("schoolId") Long schoolId,
            @Param("userId") Long userId,
            @Param("roleIds") Set<Long> roleIds
    );


    // Switch off the roles which are no longer selected

    @Modifying
    @Query(value = """
            UPDATE user_role_mapping
            SET
                status = 'INACTIVE',
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE user_id = :userId
                AND status = 'ACTIVE'
                AND role_id NOT IN (:keptRoleIds)
            """, nativeQuery = true)
    int deactivateOtherRoles(
            @Param("userId") Long userId,
            @Param("keptRoleIds") Set<Long> keptRoleIds,
            @Param("modifiedBy") Long modifiedBy
    );


    // Insert new roles and switch earlier ones back on, in one statement

    @Modifying
    @Query(value = """
            INSERT INTO user_role_mapping (
                user_id,
                role_id,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :userId,
                r.id,
                'ACTIVE',
                :modifiedBy,
                CURRENT_TIMESTAMP(6),
                :modifiedBy,
                CURRENT_TIMESTAMP(6)
            FROM school_roles r
            WHERE r.school_id = :schoolId
                AND r.id IN (:roleIds)
            ON DUPLICATE KEY UPDATE
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6),
                status = 'ACTIVE'
            """, nativeQuery = true)
    int assignRoles(
            @Param("userId") Long userId,
            @Param("schoolId") Long schoolId,
            @Param("roleIds") Set<Long> roleIds,
            @Param("modifiedBy") Long modifiedBy
    );
}
