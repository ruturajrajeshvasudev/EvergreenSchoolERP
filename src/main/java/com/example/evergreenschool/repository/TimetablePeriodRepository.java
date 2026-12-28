package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.TimetablePeriod;
import com.example.evergreenschool.repository.projection.LockedPeriodProjection;
import com.example.evergreenschool.repository.projection.TimetablePeriodProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalTime;
import java.util.Collection;
import java.util.List;

public interface TimetablePeriodRepository
        extends Repository<TimetablePeriod, Long> {

    // No rows means that the year does not exist. A year without school timings gives one
    // row with a null period.

    String TIMING = """
            SELECT
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                y.school_start_time AS schoolStartTime,
                y.school_end_time AS schoolEndTime,
                p.id AS periodId,
                p.period_type AS periodType,
                p.period_name AS periodName,
                p.start_time AS startTime,
                p.end_time AS endTime
            FROM academic_years y
            LEFT JOIN timetable_periods p
                ON p.academic_year_id = y.id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY p.start_time
            """;

    @Query(value = TIMING, nativeQuery = true)
    List<TimetablePeriodProjection> findTiming(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // The same, for saving. Locks the year and its periods, so that no lesson is added
    // and no other change of the timings is made in between.

    @Query(value = TIMING + "FOR UPDATE", nativeQuery = true)
    List<TimetablePeriodProjection> findTimingForUpdate(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // Everything that can cause a clash locks the periods of the year first: saving
    // lessons, and changing the teacher of a subject or the room of a class. So of two
    // such changes at the same moment, the second one sees the first. No rows means that
    // the class does not exist or that its year has no school timings, and so no lessons.

    @Query(value = """
            SELECT
                c.id AS classId,
                p.id AS periodId,
                p.period_type AS periodType
            FROM school_classes c
            INNER JOIN timetable_periods p
                ON p.academic_year_id = c.academic_year_id
            WHERE c.id = :classId
                AND c.school_id = :schoolId
            ORDER BY p.id
            FOR UPDATE OF p
            """, nativeQuery = true)
    List<LockedPeriodProjection> lockPeriodsOfClass(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId
    );

    @Query(value = """
            SELECT
                c.id AS classId,
                p.id AS periodId,
                p.period_type AS periodType
            FROM subjects b
            INNER JOIN school_classes c
                ON c.id = b.class_id
            INNER JOIN timetable_periods p
                ON p.academic_year_id = c.academic_year_id
            WHERE b.id = :subjectId
                AND b.school_id = :schoolId
            ORDER BY p.id
            FOR UPDATE OF p
            """, nativeQuery = true)
    List<LockedPeriodProjection> lockPeriodsOfSubject(
            @Param("schoolId") Long schoolId,
            @Param("subjectId") Long subjectId
    );


    @Modifying
    @Query(value = """
            UPDATE academic_years
            SET school_start_time = :startTime,
                school_end_time = :endTime,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :yearId
            """, nativeQuery = true)
    int saveSchoolTime(
            @Param("yearId") Long yearId,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("userId") Long userId
    );


    // The whole day in one statement: with an ID it is changed, without one it is added.
    // The caller must check that the IDs belong to this year.

    @Modifying
    @Query(value = """
            INSERT INTO timetable_periods (
                id,
                school_id,
                academic_year_id,
                period_type,
                period_name,
                start_time,
                end_time,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                item.id,
                :schoolId,
                :yearId,
                item.period_type,
                item.period_name,
                item.start_time,
                item.end_time,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:periods, '$[*]' COLUMNS (
                id BIGINT PATH '$.id',
                period_type VARCHAR(20) PATH '$.type',
                period_name VARCHAR(50) PATH '$.name',
                start_time TIME PATH '$.startTime',
                end_time TIME PATH '$.endTime'
            )) item
            ON DUPLICATE KEY UPDATE
                period_type = item.period_type,
                period_name = item.period_name,
                start_time = item.start_time,
                end_time = item.end_time,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int savePeriods(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("periods") String periods,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM timetable_periods
            WHERE id IN (:periodIds)
            """, nativeQuery = true)
    int deletePeriods(@Param("periodIds") Collection<Long> periodIds);
}
