package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.AcademicYear;
import com.example.evergreenschool.repository.projection.AcademicOptionProjection;
import com.example.evergreenschool.repository.projection.AcademicSummaryProjection;
import com.example.evergreenschool.repository.projection.AcademicYearProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Read only: academic years are added and changed by hand, see
 * db/migrations/003_academic_management.sql.
 */
public interface AcademicYearRepository
        extends Repository<AcademicYear, Long> {

    @Query(value = """
            SELECT
                id,
                year_name AS yearName,
                year_label AS yearLabel,
                start_date AS startDate,
                end_date AS endDate,
                status
            FROM academic_years
            WHERE school_id = :schoolId
            ORDER BY start_date DESC
            """, nativeQuery = true)
    List<AcademicYearProjection> findAllBySchoolId(
            @Param("schoolId") Long schoolId
    );


    // Counts for the cards: Class 5 A and B are one class and two sections, and Maths in
    // both is one subject. No yearId means the current year.

    @Query(value = """
            SELECT
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                (SELECT COUNT(DISTINCT c.class_name)
                 FROM school_classes c
                 WHERE c.academic_year_id = y.id
                     AND c.status = 'ACTIVE') AS classCount,
                (SELECT COUNT(*)
                 FROM school_classes c
                 WHERE c.academic_year_id = y.id
                     AND c.status = 'ACTIVE') AS sectionCount,
                (SELECT COUNT(DISTINCT b.subject_code)
                 FROM school_classes c
                 INNER JOIN subjects b
                     ON b.class_id = c.id
                 WHERE c.academic_year_id = y.id
                     AND c.status = 'ACTIVE'
                     AND b.status = 'ACTIVE') AS subjectCount
            FROM academic_years y
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            """, nativeQuery = true)
    Optional<AcademicSummaryProjection> findSummary(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // Every year of the school, and the active classes of the selected year only

    @Query(value = """
            SELECT
                y.id AS yearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                CASE WHEN ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
                    THEN 1 ELSE 0 END AS selected,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName
            FROM academic_years y
            LEFT JOIN school_classes c
                ON c.academic_year_id = y.id
                AND c.status = 'ACTIVE'
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            WHERE y.school_id = :schoolId
            ORDER BY y.start_date DESC, c.display_order, c.class_name, c.section_name
            """, nativeQuery = true)
    List<AcademicOptionProjection> findOptions(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    @Query(value = """
            SELECT status
            FROM academic_years
            WHERE id = :yearId
                AND school_id = :schoolId
            """, nativeQuery = true)
    Optional<String> findStatus(
            @Param("yearId") Long yearId,
            @Param("schoolId") Long schoolId
    );
}
