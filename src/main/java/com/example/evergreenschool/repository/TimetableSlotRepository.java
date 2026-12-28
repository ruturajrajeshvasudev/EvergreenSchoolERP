package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.TimetableSlot;
import com.example.evergreenschool.repository.projection.ClassTimetableProjection;
import com.example.evergreenschool.repository.projection.TeacherTimetableProjection;
import com.example.evergreenschool.repository.projection.TimetableClashProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface TimetableSlotRepository
        extends Repository<TimetableSlot, Long> {

    // The class, its active subjects and their lessons. No rows means that the class does
    // not exist here or is inactive. An inactive subject never has lessons.

    @Query(value = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                c.room AS classRoom,
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                ct.id AS classTeacherId,
                ct.employee_code AS classTeacherCode,
                ct.first_name AS classTeacherFirstName,
                ct.last_name AS classTeacherLastName,
                ct.status AS classTeacherStatus,
                b.id AS subjectId,
                b.subject_name AS subjectName,
                b.subject_code AS subjectCode,
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.status AS teacherStatus,
                s.id AS slotId,
                s.day_of_week AS dayOfWeek,
                s.period_id AS periodId,
                s.room AS slotRoom
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            LEFT JOIN users ct
                ON ct.id = c.class_teacher_id
            LEFT JOIN subjects b
                ON b.class_id = c.id
                AND b.status = 'ACTIVE'
            LEFT JOIN users u
                ON u.id = b.teacher_id
            LEFT JOIN timetable_slots s
                ON s.subject_id = b.id
            WHERE c.id = :classId
                AND c.school_id = :schoolId
                AND c.status = 'ACTIVE'
            ORDER BY b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<ClassTimetableProjection> findByClass(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId
    );


    // No rows means that the user does not exist here. Without a year ID it is the
    // current year.

    @Query(value = """
            SELECT
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.status AS teacherStatus,
                s.id AS slotId,
                s.day_of_week AS dayOfWeek,
                s.period_id AS periodId,
                b.id AS subjectId,
                b.subject_name AS subjectName,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                COALESCE(s.room, c.room) AS room
            FROM users u
            LEFT JOIN (
                subjects b
                INNER JOIN school_classes c
                    ON c.id = b.class_id
                    AND c.status = 'ACTIVE'
                INNER JOIN academic_years y
                    ON y.id = c.academic_year_id
                    AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
                INNER JOIN timetable_slots s
                    ON s.subject_id = b.id
            )
                ON b.teacher_id = u.id
                AND b.school_id = u.school_id
            WHERE u.id = :teacherId
                AND u.school_id = :schoolId
            """, nativeQuery = true)
    List<TeacherTimetableProjection> findByTeacher(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("yearId") Long yearId
    );


    // Lessons of other classes that clash with those of this class: the same day and
    // period, and the same teacher or room. A period belongs to one year, so other years
    // are never compared. Without a teacher or room there is nothing to clash.

    @Query(value = """
            SELECT
                other.day_of_week AS dayOfWeek,
                p.period_name AS periodName,
                oc.class_name AS className,
                oc.section_name AS sectionName,
                COALESCE(ob.teacher_id = mb.teacher_id, 0) AS sameTeacher,
                u.first_name AS firstName,
                u.last_name AS lastName,
                COALESCE(other.room, oc.room) AS room
            FROM timetable_slots mine
            INNER JOIN subjects mb
                ON mb.id = mine.subject_id
            INNER JOIN school_classes mc
                ON mc.id = mine.class_id
                AND mc.status = 'ACTIVE'
            INNER JOIN timetable_periods p
                ON p.id = mine.period_id
            INNER JOIN timetable_slots other
                ON other.period_id = mine.period_id
                AND other.day_of_week = mine.day_of_week
                AND other.class_id <> mine.class_id
            INNER JOIN subjects ob
                ON ob.id = other.subject_id
            INNER JOIN school_classes oc
                ON oc.id = other.class_id
                AND oc.status = 'ACTIVE'
            LEFT JOIN users u
                ON u.id = ob.teacher_id
            WHERE mine.class_id = :classId
                AND (
                    ob.teacher_id = mb.teacher_id
                    OR COALESCE(other.room, oc.room) = COALESCE(mine.room, mc.room)
                )
            ORDER BY
                FIELD(other.day_of_week, 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY',
                    'FRIDAY', 'SATURDAY', 'SUNDAY'),
                p.start_time,
                oc.id
            LIMIT 5
            """, nativeQuery = true)
    List<TimetableClashProjection> findClashes(@Param("classId") Long classId);


    // All new lessons in one insert. The caller must check the subjects and periods.

    @Modifying
    @Query(value = """
            INSERT INTO timetable_slots (
                school_id,
                class_id,
                subject_id,
                day_of_week,
                period_id,
                room,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :schoolId,
                :classId,
                item.subject_id,
                item.day_of_week,
                item.period_id,
                item.room,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:slots, '$[*]' COLUMNS (
                subject_id BIGINT PATH '$.subjectId',
                day_of_week VARCHAR(10) PATH '$.day',
                period_id BIGINT PATH '$.periodId',
                room VARCHAR(50) PATH '$.room'
            )) item
            """, nativeQuery = true)
    int addSlots(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId,
            @Param("slots") String slots,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE timetable_slots
            SET subject_id = :subjectId,
                day_of_week = :day,
                period_id = :periodId,
                room = :room,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :slotId
                AND class_id = :classId
            """, nativeQuery = true)
    int updateSlot(
            @Param("classId") Long classId,
            @Param("slotId") Long slotId,
            @Param("subjectId") Long subjectId,
            @Param("day") String day,
            @Param("periodId") Long periodId,
            @Param("room") String room,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM timetable_slots
            WHERE id = :slotId
                AND class_id = :classId
            """, nativeQuery = true)
    int deleteSlot(
            @Param("classId") Long classId,
            @Param("slotId") Long slotId
    );


    @Modifying
    @Query(value = """
            DELETE FROM timetable_slots
            WHERE subject_id = :subjectId
            """, nativeQuery = true)
    int deleteSlotsOfSubject(@Param("subjectId") Long subjectId);


    @Query(value = """
            SELECT COUNT(*)
            FROM timetable_slots
            WHERE period_id IN (:periodIds)
            """, nativeQuery = true)
    int countInPeriods(@Param("periodIds") Collection<Long> periodIds);


    @Modifying
    @Query(value = """
            DELETE FROM timetable_slots
            WHERE period_id IN (:periodIds)
            """, nativeQuery = true)
    int deleteInPeriods(@Param("periodIds") Collection<Long> periodIds);
}
