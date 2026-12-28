package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.StudentAcademicMapping;
import com.example.evergreenschool.repository.projection.PlacementStateProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StudentAcademicMappingRepository
        extends Repository<StudentAcademicMapping, Long> {

    // Inserts nothing if the class does not belong to the year or the school, if it is
    // inactive, or if the year is archived

    @Modifying
    @Query(value = """
            INSERT INTO student_academic_mapping (
                school_id,
                student_id,
                academic_year_id,
                class_id,
                roll_number,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                y.school_id,
                :studentId,
                y.id,
                c.id,
                :rollNumber,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM academic_years y
            INNER JOIN school_classes c
                ON c.id = :classId
                AND c.academic_year_id = y.id
            WHERE y.id = :yearId
                AND y.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
                AND c.status = 'ACTIVE'
            """, nativeQuery = true)
    int create(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId,
            @Param("rollNumber") String rollNumber,
            @Param("userId") Long userId
    );


    // Changes nothing if the student is not in that year yet, or for the same reasons
    // as above. A student can stay in a class that became inactive. What was requested for
    // the next year belongs to the old class, so it is removed when the class changes. It
    // must come before class_id, because MySQL sets the columns from the top.

    @Modifying
    @Query(value = """
            UPDATE student_academic_mapping m
            INNER JOIN academic_years y
                ON y.id = m.academic_year_id
            INNER JOIN school_classes c
                ON c.id = :classId
                AND c.academic_year_id = y.id
            SET
                m.promotion_decision = IF(m.class_id = c.id, m.promotion_decision, NULL),
                m.next_class_id = IF(m.class_id = c.id, m.next_class_id, NULL),
                m.class_id = c.id,
                m.roll_number = :rollNumber,
                m.modified_by = :userId,
                m.updated_at = CURRENT_TIMESTAMP(6)
            WHERE m.student_id = :studentId
                AND m.academic_year_id = :yearId
                AND m.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
                AND (m.class_id = c.id OR c.status = 'ACTIVE')
            """, nativeQuery = true)
    int update(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId,
            @Param("rollNumber") String rollNumber,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved

    @Query(value = """
            SELECT
                y.status AS yearStatus,
                c.status AS classStatus
            FROM academic_years y
            LEFT JOIN school_classes c
                ON c.id = :classId
                AND c.academic_year_id = y.id
            WHERE y.id = :yearId
                AND y.school_id = :schoolId
            """, nativeQuery = true)
    Optional<PlacementStateProjection> findPlacementState(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId
    );
}
