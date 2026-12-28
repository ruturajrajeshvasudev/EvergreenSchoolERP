package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.Holiday;
import com.example.evergreenschool.repository.projection.HolidayProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface HolidayRepository
        extends Repository<Holiday, Long> {

    @Query(value = """
            SELECT
                id,
                holiday_date AS holidayDate,
                holiday_name AS holidayName
            FROM holidays
            WHERE school_id = :schoolId
                AND holiday_date BETWEEN :fromDate AND :toDate
            ORDER BY holiday_date
            """, nativeQuery = true)
    List<HolidayProjection> findHolidays(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );


    // Run before addHolidays. Gives the new holidays back to pending and approved
    // leaves. A weekly off or an earlier holiday was never counted, and a long leave
    // counts every day, so these do not change.

    @Modifying
    @Query(value = """
            WITH RECURSIVE days (day) AS (
                SELECT CAST(:startDate AS DATE)
                UNION ALL
                SELECT day + INTERVAL 1 DAY
                FROM days
                WHERE day < :endDate
            )
            UPDATE leave_requests lr
            INNER JOIN (
                SELECT
                    l.id,
                    COUNT(*) AS new_holidays
                FROM days d
                INNER JOIN leave_requests l
                    ON l.school_id = :schoolId
                    AND l.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                    AND d.day BETWEEN l.start_date AND l.end_date
                INNER JOIN leave_types t
                    ON t.id = l.leave_type_id
                    AND t.long_leave = FALSE
                LEFT JOIN hrms_settings hs
                    ON hs.school_id = l.school_id
                LEFT JOIN holidays h
                    ON h.school_id = l.school_id
                    AND h.holiday_date = d.day
                WHERE h.id IS NULL
                    AND NOT FIND_IN_SET(
                        ELT(WEEKDAY(d.day) + 1, 'MONDAY', 'TUESDAY', 'WEDNESDAY',
                            'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'),
                        COALESCE(hs.weekly_offs, 'SUNDAY'))
                GROUP BY l.id
            ) changed
                ON changed.id = lr.id
            SET
                lr.days = IF(lr.half_day, 0, GREATEST(lr.days - changed.new_holidays, 0)),
                lr.updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int giveBackLeaveDays(
            @Param("schoolId") Long schoolId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );


    // Run before deleteHoliday. The opposite of giveBackLeaveDays: the day is a
    // working day again, so the leaves on it count it.

    @Modifying
    @Query(value = """
            UPDATE leave_requests lr
            INNER JOIN holidays h
                ON h.school_id = lr.school_id
                AND h.holiday_date BETWEEN lr.start_date AND lr.end_date
            INNER JOIN leave_types t
                ON t.id = lr.leave_type_id
                AND t.long_leave = FALSE
            LEFT JOIN hrms_settings hs
                ON hs.school_id = lr.school_id
            SET
                lr.days = IF(lr.half_day, 0.5,
                    LEAST(lr.days + 1, DATEDIFF(lr.end_date, lr.start_date) + 1)),
                lr.updated_at = CURRENT_TIMESTAMP(6)
            WHERE h.id = :holidayId
                AND lr.school_id = :schoolId
                AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                AND NOT FIND_IN_SET(
                    ELT(WEEKDAY(h.holiday_date) + 1, 'MONDAY', 'TUESDAY', 'WEDNESDAY',
                        'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'),
                    COALESCE(hs.weekly_offs, 'SUNDAY'))
            """, nativeQuery = true)
    int takeBackLeaveDay(
            @Param("schoolId") Long schoolId,
            @Param("holidayId") Long holidayId
    );


    // One row per day. A day that is already a holiday is left as it is.

    @Modifying
    @Query(value = """
            INSERT INTO holidays (
                school_id,
                holiday_date,
                holiday_name,
                created_by,
                created_at
            )
            WITH RECURSIVE days (day) AS (
                SELECT CAST(:startDate AS DATE)
                UNION ALL
                SELECT day + INTERVAL 1 DAY
                FROM days
                WHERE day < :endDate
            )
            SELECT
                s.id,
                d.day,
                :holidayName,
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM schools s
            CROSS JOIN days d
            LEFT JOIN holidays h
                ON h.school_id = s.id
                AND h.holiday_date = d.day
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
                AND h.id IS NULL
            """, nativeQuery = true)
    int addHolidays(
            @Param("schoolId") Long schoolId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("holidayName") String holidayName,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM holidays
            WHERE id = :holidayId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int deleteHoliday(
            @Param("schoolId") Long schoolId,
            @Param("holidayId") Long holidayId
    );
}
