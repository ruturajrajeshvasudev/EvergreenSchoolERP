package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.GradeRange;
import com.example.evergreenschool.repository.projection.GradeRangeProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GradeRangeRepository
        extends Repository<GradeRange, Long> {

    // No rows means that the year does not exist here

    @Query(value = """
            SELECT
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                g.grade_name AS gradeName,
                g.min_percentage AS minPercentage
            FROM academic_years y
            LEFT JOIN grade_ranges g
                ON g.academic_year_id = y.id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY g.min_percentage DESC
            """, nativeQuery = true)
    List<GradeRangeProjection> findGrades(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // Before saving. Two changes of one year wait for each other.

    @Query(value = """
            SELECT id
            FROM academic_years
            WHERE school_id = :schoolId
                AND ((:yearId IS NULL AND status = 'CURRENT') OR id = :yearId)
            FOR UPDATE
            """, nativeQuery = true)
    Optional<Long> lockYear(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // How many classes already have report cards in this year

    @Query(value = """
            SELECT COUNT(*)
            FROM exams e
            INNER JOIN exam_classes ec
                ON ec.exam_id = e.id
                AND ec.status = 'LOCKED'
            WHERE e.academic_year_id = :yearId
            """, nativeQuery = true)
    int countLockedClasses(@Param("yearId") Long yearId);


    @Modifying
    @Query(value = """
            DELETE FROM grade_ranges
            WHERE academic_year_id = :yearId
            """, nativeQuery = true)
    int deleteGrades(@Param("yearId") Long yearId);


    @Modifying
    @Query(value = """
            INSERT INTO grade_ranges (
                school_id,
                academic_year_id,
                grade_name,
                min_percentage,
                created_by,
                created_at
            )
            SELECT
                :schoolId,
                :yearId,
                item.grade,
                item.min_percentage,
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:grades, '$[*]' COLUMNS (
                grade VARCHAR(10) PATH '$.grade',
                min_percentage DECIMAL(5, 2) PATH '$.minPercentage'
            )) item
            """, nativeQuery = true)
    int addGrades(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("grades") String grades,
            @Param("userId") Long userId
    );
}
