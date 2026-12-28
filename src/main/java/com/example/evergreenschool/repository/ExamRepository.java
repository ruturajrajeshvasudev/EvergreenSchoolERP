package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.Exam;
import com.example.evergreenschool.repository.projection.ExamListProjection;
import com.example.evergreenschool.repository.projection.ExamProgressProjection;
import com.example.evergreenschool.repository.projection.ExamYearProjection;
import com.example.evergreenschool.repository.projection.LockedExamProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExamRepository extends JpaRepository<Exam, Long> {

    // No rows means that the year does not exist here. Without a year ID it is the
    // current year.

    @Query(value = """
            SELECT
                id AS academicYearId,
                year_name AS yearName,
                status AS yearStatus,
                start_date AS yearStart,
                end_date AS yearEnd
            FROM academic_years
            WHERE school_id = :schoolId
                AND ((:yearId IS NULL AND status = 'CURRENT') OR id = :yearId)
            """, nativeQuery = true)
    Optional<ExamYearProjection> findYear(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // The exams of a year, with the classes in which this user enters marks: as their
    // class teacher, or as the teacher of a subject. No rows means that the year does not
    // exist. Drafts only for the Super Admin.

    @Query(value = """
            SELECT
                e.id AS examId,
                e.exam_name AS examName,
                e.description,
                e.start_date AS startDate,
                e.end_date AS endDate,
                e.status AS examStatus,
                (
                    SELECT COUNT(*)
                    FROM exam_classes total
                    WHERE total.exam_id = e.id
                ) AS totalClasses,
                (
                    SELECT COUNT(*)
                    FROM exam_classes locked
                    WHERE locked.exam_id = e.id
                        AND locked.status = 'LOCKED'
                ) AS lockedClasses,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                ec.status AS classStatus,
                COALESCE(c.class_teacher_id = :userId, 0) AS classTeacher
            FROM academic_years y
            LEFT JOIN exams e
                ON e.academic_year_id = y.id
                AND (:superAdmin = TRUE OR e.status = 'OPEN')
            LEFT JOIN (
                exam_classes ec
                INNER JOIN school_classes c
                    ON c.id = ec.class_id
            )
                ON ec.exam_id = e.id
                AND (
                    c.class_teacher_id = :userId
                    OR EXISTS(
                        SELECT 1
                        FROM subjects b
                        WHERE b.class_id = c.id
                            AND b.teacher_id = :userId
                            AND (b.status = 'ACTIVE' OR EXISTS(
                                SELECT 1
                                FROM exam_subjects x
                                WHERE x.exam_id = e.id
                                    AND x.subject_id = b.id
                            ))
                    )
                )
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY
                e.start_date DESC,
                e.id DESC,
                c.display_order,
                c.class_name,
                c.section_name
            """, nativeQuery = true)
    List<ExamListProjection> findExams(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("userId") Long userId,
            @Param("superAdmin") boolean superAdmin
    );


    // One exam with the progress of every class

    @Query(value = """
            SELECT
                e.id AS examId,
                e.exam_name AS examName,
                e.description,
                e.start_date AS startDate,
                e.end_date AS endDate,
                e.status AS examStatus,
                y.id AS academicYearId,
                y.year_name AS yearName,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                ec.status AS classStatus,
                ec.locked_at AS lockedAt,
                ct.id AS classTeacherId,
                ct.employee_code AS employeeCode,
                ct.first_name AS firstName,
                ct.last_name AS lastName,
                ct.status AS teacherStatus,
                COUNT(DISTINCT roster.student_id) AS students,
                COUNT(DISTINCT x.id) AS subjects,
                COALESCE(SUM(
            """ + ExamMarkRepository.COMPLETE + """
                ), 0) AS marksEntered
            FROM exams e
            INNER JOIN academic_years y
                ON y.id = e.academic_year_id
            INNER JOIN exam_classes ec
                ON ec.exam_id = e.id
            INNER JOIN school_classes c
                ON c.id = ec.class_id
            LEFT JOIN users ct
                ON ct.id = c.class_teacher_id
            LEFT JOIN exam_subjects x
                ON x.exam_id = ec.exam_id
                AND x.class_id = ec.class_id
            """ + ExamMarkRepository.ROSTER + """
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
                AND mk.student_id = roster.student_id
            WHERE e.id = :examId
                AND e.school_id = :schoolId
            GROUP BY ec.exam_id, ec.class_id
            ORDER BY c.display_order, c.class_name, c.section_name
            """, nativeQuery = true)
    List<ExamProgressProjection> findProgress(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId
    );


    // Everything that changes an exam, its classes or a lock first locks the exam, then
    // the class. So two of them wait for each other and never lock each other out.

    @Query(value = """
            SELECT
                e.academic_year_id AS academicYearId,
                e.status AS examStatus,
                y.status AS yearStatus,
                y.start_date AS yearStart,
                y.end_date AS yearEnd
            FROM exams e
            INNER JOIN academic_years y
                ON y.id = e.academic_year_id
            WHERE e.id = :examId
                AND e.school_id = :schoolId
            FOR UPDATE OF e
            """, nativeQuery = true)
    Optional<LockedExamProjection> lockExam(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId
    );


    @Modifying
    @Query(value = """
            UPDATE exams
            SET exam_name = :examName,
                description = :description,
                start_date = :startDate,
                end_date = :endDate,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :examId
            """, nativeQuery = true)
    int updateExam(
            @Param("examId") Long examId,
            @Param("examName") String examName,
            @Param("description") String description,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE exams
            SET status = 'OPEN',
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :examId
            """, nativeQuery = true)
    int openExam(
            @Param("examId") Long examId,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM exams
            WHERE id = :examId
            """, nativeQuery = true)
    int deleteExam(@Param("examId") Long examId);
}
