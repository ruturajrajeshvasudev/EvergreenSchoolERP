package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolEvent;
import com.example.evergreenschool.repository.projection.CalendarItemProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface SchoolEventRepository
        extends JpaRepository<SchoolEvent, Long> {

    // The holidays and events with at least one day in the period, in one query.
    //
    // A holiday of several days is saved as one row per day. Days that follow each other
    // and have the same name become one item: for them, the date minus the row number is
    // the same. windowStart is earlier than fromDate by the longest possible holiday or
    // event, so that one that started before the period keeps its real start date.

    @Query(value = """
            SELECT
                type,
                eventId,
                heading,
                description,
                startDate,
                endDate
            FROM (
                SELECT
                    'HOLIDAY' AS type,
                    NULL AS eventId,
                    MIN(days.holiday_name) AS heading,
                    NULL AS description,
                    MIN(days.holiday_date) AS startDate,
                    MAX(days.holiday_date) AS endDate
                FROM (
                    SELECT
                        h.holiday_name,
                        h.holiday_date,
                        h.holiday_date - INTERVAL ROW_NUMBER() OVER (
                            PARTITION BY h.holiday_name
                            ORDER BY h.holiday_date
                        ) DAY AS block
                    FROM holidays h
                    WHERE h.school_id = :schoolId
                        AND h.holiday_date >= :windowStart
                ) days
                GROUP BY days.holiday_name, days.block
                HAVING MIN(days.holiday_date) <= :toDate
                    AND MAX(days.holiday_date) >= :fromDate
                UNION ALL
                SELECT
                    'EVENT',
                    e.id,
                    e.heading,
                    e.description,
                    e.start_date,
                    e.end_date
                FROM school_events e
                WHERE e.school_id = :schoolId
                    AND e.start_date BETWEEN :windowStart AND :toDate
                    AND e.end_date >= :fromDate
            ) items
            ORDER BY startDate, type DESC, endDate, heading, eventId
            LIMIT :maxItems
            """, nativeQuery = true)
    List<CalendarItemProjection> findCalendar(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("windowStart") LocalDate windowStart,
            @Param("maxItems") int maxItems
    );


    @Modifying
    @Query(value = """
            UPDATE school_events
            SET heading = :heading,
                description = :description,
                start_date = :startDate,
                end_date = :endDate,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :eventId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int updateEvent(
            @Param("schoolId") Long schoolId,
            @Param("eventId") Long eventId,
            @Param("heading") String heading,
            @Param("description") String description,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM school_events
            WHERE id = :eventId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int deleteEvent(
            @Param("schoolId") Long schoolId,
            @Param("eventId") Long eventId
    );
}
