package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolModuleMapping;
import com.example.evergreenschool.repository.projection.SchoolModuleProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface SchoolModuleMappingRepository
        extends Repository<SchoolModuleMapping, Long> {

    @Query(value = """
            SELECT
                sm.id,
                sm.school_id AS schoolId,
                sm.module_id AS moduleId,
                m.module_key AS moduleKey,
                m.module_name AS moduleName,
                sm.status
            FROM school_module_mapping sm
            INNER JOIN modules m
                ON m.id = sm.module_id
            WHERE sm.school_id = :schoolId
                AND sm.status = 'ACTIVE'
                AND m.status = 'ACTIVE'
            ORDER BY sm.module_id
            """, nativeQuery = true)
    List<SchoolModuleProjection> findActiveModulesBySchoolId(
            @Param("schoolId") Long schoolId
    );


    // How many of the selected modules exist and can be purchased

    @Query(value = """
            SELECT COUNT(*)
            FROM modules
            WHERE id IN (:moduleIds)
                AND status = 'ACTIVE'
            """, nativeQuery = true)
    long countActiveModules(
            @Param("moduleIds") Set<Long> moduleIds
    );


    // Deactivate modules which are no longer purchased

    @Modifying
    @Query(value = """
            UPDATE school_module_mapping
            SET status = 'INACTIVE'
            WHERE school_id = :schoolId
                AND status = 'ACTIVE'
                AND module_id NOT IN (:moduleIds)
            """, nativeQuery = true)
    int deactivateRemovedModules(
            @Param("schoolId") Long schoolId,
            @Param("moduleIds") Set<Long> moduleIds
    );


    // Deactivate all modules when the selection is empty

    @Modifying
    @Query(value = """
            UPDATE school_module_mapping
            SET status = 'INACTIVE'
            WHERE school_id = :schoolId
                AND status = 'ACTIVE'
            """, nativeQuery = true)
    int deactivateAllModules(
            @Param("schoolId") Long schoolId
    );


    // Insert new mappings or reactivate existing ones. A mapping keeps its ID,
    // so the roles get a module back that is purchased again.

    @Modifying
    @Query(value = """
            INSERT INTO school_module_mapping (school_id, module_id, status)
            SELECT :schoolId, id, 'ACTIVE'
            FROM modules
            WHERE id IN (:moduleIds)
                AND status = 'ACTIVE'
            ON DUPLICATE KEY UPDATE status = 'ACTIVE'
            """, nativeQuery = true)
    int activateModules(
            @Param("schoolId") Long schoolId,
            @Param("moduleIds") Set<Long> moduleIds
    );
}