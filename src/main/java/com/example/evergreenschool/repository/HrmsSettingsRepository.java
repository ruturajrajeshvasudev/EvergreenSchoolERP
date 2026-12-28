package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.HrmsSettings;
import com.example.evergreenschool.repository.projection.HrmsSettingsProjection;
import com.example.evergreenschool.repository.projection.SchoolCalendarProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HrmsSettingsRepository
        extends Repository<HrmsSettings, Long> {

    // Empty means that the school does not exist or is deleted. A school that never saved its
    // settings gets the usual ones.

    @Query(value = """
            SELECT
                COALESCE(hs.weekly_offs, 'SUNDAY') AS weeklyOffs,
                COALESCE(hs.leave_year_start_month, 4) AS leaveYearStartMonth
            FROM schools s
            LEFT JOIN hrms_settings hs
                ON hs.school_id = s.id
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
            """, nativeQuery = true)
    Optional<HrmsSettingsProjection> findSettings(@Param("schoolId") Long schoolId);


    // The settings on every row, with one row per holiday, or one row without a holiday

    @Query(value = """
            SELECT
                COALESCE(hs.weekly_offs, 'SUNDAY') AS weeklyOffs,
                COALESCE(hs.leave_year_start_month, 4) AS leaveYearStartMonth,
                h.holiday_date AS holidayDate,
                h.holiday_name AS holidayName
            FROM schools s
            LEFT JOIN hrms_settings hs
                ON hs.school_id = s.id
            LEFT JOIN holidays h
                ON h.school_id = s.id
                AND h.holiday_date BETWEEN :fromDate AND :toDate
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
            """, nativeQuery = true)
    List<SchoolCalendarProjection> findCalendar(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );


    // Saves nothing if the school does not exist or is deleted

    @Modifying
    @Query(value = """
            INSERT INTO hrms_settings (
                school_id,
                weekly_offs,
                leave_year_start_month,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                s.id,
                :weeklyOffs,
                :startMonth,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM schools s
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
            ON DUPLICATE KEY UPDATE
                weekly_offs = :weeklyOffs,
                leave_year_start_month = :startMonth,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int saveSettings(
            @Param("schoolId") Long schoolId,
            @Param("weeklyOffs") String weeklyOffs,
            @Param("startMonth") int startMonth,
            @Param("userId") Long userId
    );
}
