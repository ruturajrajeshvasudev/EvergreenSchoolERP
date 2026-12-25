package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolModuleMapping;
import com.example.evergreenschool.repository.projection.SchoolModuleProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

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
            @Param("schoolId") String schoolId
    );
}