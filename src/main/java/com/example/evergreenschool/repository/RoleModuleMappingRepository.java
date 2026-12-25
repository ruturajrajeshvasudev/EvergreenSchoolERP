package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.RoleModuleMapping;
import com.example.evergreenschool.repository.projection.RoleModuleProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface RoleModuleMappingRepository
        extends Repository<RoleModuleMapping, Long> {


    // Validate role and lock it during permission updates

    @Query(value = """
            SELECT id
            FROM school_roles
            WHERE id = :roleId
                AND school_id = :schoolId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<Long> lockRole(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId
    );


    // Check whether the role belongs to the school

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


    // Fetch only active modules assigned to the role

    @Query(value = """
            SELECT
                sm.id AS schoolModuleMappingId,
                m.id AS moduleId,
                m.module_key AS moduleKey,
                m.module_name AS moduleName
            FROM role_module_mapping rmm
            
            INNER JOIN school_roles sr
                ON sr.id = rmm.role_id
            
            INNER JOIN school_module_mapping sm
                ON sm.id = rmm.school_module_mapping_id
                AND sm.school_id = sr.school_id
            
            INNER JOIN modules m
                ON m.id = sm.module_id
            
            WHERE rmm.role_id = :roleId
                AND sr.school_id = :schoolId
                AND rmm.status = 'ACTIVE'
                AND sm.status = 'ACTIVE'
                AND m.status = 'ACTIVE'
            
            ORDER BY m.module_name
            """, nativeQuery = true)
    List<RoleModuleProjection> findRoleModules(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId
    );


    // Validate all selected purchased modules

    @Query(value = """
            SELECT sm.id
            FROM school_module_mapping sm
            INNER JOIN modules m
                ON m.id = sm.module_id
            WHERE sm.school_id = :schoolId
                AND sm.id IN (:mappingIds)
                AND sm.status = 'ACTIVE'
                AND m.status = 'ACTIVE'
            FOR UPDATE
            """, nativeQuery = true)
    List<Long> findValidMappingIds(
            @Param("schoolId") String schoolId,
            @Param("mappingIds") Set<Long> mappingIds
    );


    // Deactivate modules which are no longer selected

    @Modifying
    @Query(value = """
            UPDATE role_module_mapping rmm
            INNER JOIN school_roles sr
                ON sr.id = rmm.role_id
            SET
                rmm.status = 'INACTIVE',
                rmm.modified_by = :userId,
                rmm.updated_at = CURRENT_TIMESTAMP(6)
            WHERE rmm.role_id = :roleId
                AND sr.school_id = :schoolId
                AND rmm.status = 'ACTIVE'
                AND rmm.school_module_mapping_id
                    NOT IN (:mappingIds)
            """, nativeQuery = true)
    int deactivateUnselectedModules(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId,
            @Param("mappingIds") Set<Long> mappingIds,
            @Param("userId") Long userId
    );


    // Deactivate all modules when selection is empty

    @Modifying
    @Query(value = """
            UPDATE role_module_mapping rmm
            INNER JOIN school_roles sr
                ON sr.id = rmm.role_id
            SET
                rmm.status = 'INACTIVE',
                rmm.modified_by = :userId,
                rmm.updated_at = CURRENT_TIMESTAMP(6)
            WHERE rmm.role_id = :roleId
                AND sr.school_id = :schoolId
                AND rmm.status = 'ACTIVE'
            """, nativeQuery = true)
    int deactivateAllModules(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId,
            @Param("userId") Long userId
    );


    // Insert new mappings or reactivate existing mappings

    @Modifying
    @Query(value = """
            INSERT INTO role_module_mapping (
                role_id,
                school_module_mapping_id,
                status,
                created_by,
                created_at,
                updated_at
            )
            SELECT
                sr.id,
                sm.id,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                CURRENT_TIMESTAMP(6)
            FROM school_module_mapping sm
            
            INNER JOIN modules m
                ON m.id = sm.module_id
            
            INNER JOIN school_roles sr
                ON sr.school_id = sm.school_id
                AND sr.id = :roleId
            
            WHERE sm.school_id = :schoolId
                AND sm.id IN (:mappingIds)
                AND sm.status = 'ACTIVE'
                AND m.status = 'ACTIVE'
            
            ON DUPLICATE KEY UPDATE
                modified_by = IF(
                    role_module_mapping.status = 'INACTIVE',
                    :userId,
                    role_module_mapping.modified_by
                ),
                updated_at = IF(
                    role_module_mapping.status = 'INACTIVE',
                    CURRENT_TIMESTAMP(6),
                    role_module_mapping.updated_at
                ),
                status = 'ACTIVE'
            """, nativeQuery = true)
    int assignModules(
            @Param("roleId") Long roleId,
            @Param("schoolId") String schoolId,
            @Param("mappingIds") Set<Long> mappingIds,
            @Param("userId") Long userId
    );
}