package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.ClassAttendance;
import com.example.evergreenschool.repository.projection.ClassAttendanceProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface ClassAttendanceRepository
        extends Repository<ClassAttendance, ClassAttendance.Key> {

    // The access check, the calendar and the students of one day, in one query. No rows
    // means that the user is not the class teacher of this class.
    //
    // Who belongs to the day:
    // - Everybody who was saved for it, also if they changed class since.
    // - The active students of the class, as long as the day was not submitted, and all
    //   through today, so that a student registered this morning can still be added.
    // - Not who was already marked in another class that day. Only a student whose class
    //   row changed on that day or later can be, so MySQL looks that up only for them.

    String SHEET = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.start_date AS yearStart,
                y.end_date AS yearEnd,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping asm
                    INNER JOIN modules am
                        ON am.id = asm.module_id
                    WHERE asm.school_id = c.school_id
                        AND asm.status = 'ACTIVE'
                        AND am.module_key = 'ATTENDANCE'
                        AND am.status = 'ACTIVE'
                ) AS attendanceEnabled,
                ca.class_id IS NOT NULL AS submitted,
                COALESCE(hs.weekly_offs, 'SUNDAY') AS weeklyOffs,
                h.holiday_name AS holidayName,
                st.id AS studentId,
                sm.roll_number AS rollNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                CASE
                    WHEN ab.student_id IS NOT NULL THEN 'ABSENT'
                    WHEN roster.saved = 1 THEN 'PRESENT'
                END AS status
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
                AND y.status = 'CURRENT'
            LEFT JOIN hrms_settings hs
                ON hs.school_id = c.school_id
            LEFT JOIN holidays h
                ON h.school_id = c.school_id
                AND h.holiday_date = :date
            LEFT JOIN class_attendance ca
                ON ca.class_id = c.id
                AND ca.attendance_date = :date
            LEFT JOIN LATERAL (
                SELECT
                    ids.student_id,
                    MAX(ids.saved) AS saved
                FROM (
                    SELECT
                        saved_ids.student_id,
                        1 AS saved
                    FROM JSON_TABLE(ca.student_ids, '$[*]'
                        COLUMNS (student_id BIGINT PATH '$')) saved_ids
                    UNION ALL
                    SELECT
                        m.student_id,
                        0 AS saved
                    FROM student_academic_mapping m
                    INNER JOIN students s
                        ON s.id = m.student_id
                    WHERE m.class_id = c.id
                        AND m.status = 'ACTIVE'
                        AND s.status = 'ACTIVE'
                        AND s.admission_date <= :date
                        AND (ca.class_id IS NULL OR :date = :today)
                        AND NOT (
                            m.updated_at >= :date
                            AND EXISTS(
                                SELECT 1
                                FROM class_attendance other
                                WHERE other.school_id = c.school_id
                                    AND other.attendance_date = :date
                                    AND other.class_id <> c.id
                                    AND m.student_id MEMBER OF (other.student_ids)
                            )
                        )
                ) ids
                GROUP BY ids.student_id
            ) roster
                ON TRUE
            LEFT JOIN students st
                ON st.id = roster.student_id
            LEFT JOIN student_academic_mapping sm
                ON sm.student_id = st.id
                AND sm.academic_year_id = y.id
            LEFT JOIN student_absences ab
                ON ab.class_id = c.id
                AND ab.attendance_date = :date
                AND ab.student_id = st.id
            WHERE c.id = :classId
                AND c.school_id = :schoolId
                AND c.class_teacher_id = :teacherId
                AND c.status = 'ACTIVE'
            ORDER BY
                sm.roll_number IS NULL,
                LENGTH(sm.roll_number),
                sm.roll_number,
                st.first_name,
                st.id
            """;

    @Query(value = SHEET, nativeQuery = true)
    List<ClassAttendanceProjection> findSheet(
            @Param("classId") Long classId,
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("date") LocalDate date,
            @Param("today") LocalDate today
    );


    // The same, for saving. The lock makes two submits of one class wait for each other,
    // and nobody can change its class teacher in between.

    @Query(value = SHEET + "FOR UPDATE OF c", nativeQuery = true)
    List<ClassAttendanceProjection> findSheetForUpdate(
            @Param("classId") Long classId,
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("date") LocalDate date,
            @Param("today") LocalDate today
    );


    // Returns 1 for a new day, and 2 if the day was there already

    @Modifying
    @Query(value = """
            INSERT INTO class_attendance (
                class_id,
                attendance_date,
                school_id,
                student_ids,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            VALUES (
                :classId,
                :date,
                :schoolId,
                :studentIds,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            )
            ON DUPLICATE KEY UPDATE
                student_ids = :studentIds,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int saveDay(
            @Param("classId") Long classId,
            @Param("date") LocalDate date,
            @Param("schoolId") Long schoolId,
            @Param("studentIds") String studentIds,
            @Param("userId") Long userId
    );


    // For a correction: students who are not absent any more

    @Modifying
    @Query(value = """
            DELETE FROM student_absences
            WHERE class_id = :classId
                AND attendance_date = :date
                AND student_id NOT IN (:absentIds)
            """, nativeQuery = true)
    int deleteOtherAbsences(
            @Param("classId") Long classId,
            @Param("date") LocalDate date,
            @Param("absentIds") Collection<Long> absentIds
    );


    // All absent students in one insert. Who is already saved as absent stays as they are.
    // Without the index name MySQL may read, and lock, every student of a small school.

    @Modifying
    @Query(value = """
            INSERT INTO student_absences (
                class_id,
                attendance_date,
                student_id,
                school_id,
                created_by,
                created_at
            )
            SELECT
                :classId,
                :date,
                st.id,
                st.school_id,
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM students st FORCE INDEX (PRIMARY)
            WHERE st.id IN (:absentIds)
                AND st.school_id = :schoolId
                AND NOT EXISTS (
                    SELECT 1
                    FROM student_absences saved
                    WHERE saved.class_id = :classId
                        AND saved.attendance_date = :date
                        AND saved.student_id = st.id
                )
            """, nativeQuery = true)
    int addAbsences(
            @Param("classId") Long classId,
            @Param("date") LocalDate date,
            @Param("schoolId") Long schoolId,
            @Param("absentIds") Collection<Long> absentIds,
            @Param("userId") Long userId
    );
}
