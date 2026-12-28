package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.ExamClass;
import com.example.evergreenschool.repository.projection.ExamClassProjection;
import com.example.evergreenschool.repository.projection.ExamResultHeaderProjection;
import com.example.evergreenschool.repository.projection.ExamSubjectProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExamClassRepository
        extends Repository<ExamClass, ExamClass.Key> {

    String DETAILS = """
                e.id AS examId,
                e.exam_name AS examName,
                e.start_date AS startDate,
                e.end_date AS endDate,
                e.status AS examStatus,
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                ec.status AS classStatus,
                ec.locked_at AS lockedAt,
                ec.reopened_at AS reopenedAt,
                ct.id AS classTeacherId,
                ct.employee_code AS employeeCode,
                ct.first_name AS firstName,
                ct.last_name AS lastName,
                ct.status AS teacherStatus
            """;

    String FROM_CLASS = """
            FROM exam_classes ec
            INNER JOIN exams e
                ON e.id = ec.exam_id
            INNER JOIN school_classes c
                ON c.id = ec.class_id
            INNER JOIN academic_years y
                ON y.id = e.academic_year_id
            LEFT JOIN users ct
                ON ct.id = c.class_teacher_id
            """;

    String ONE_CLASS = "SELECT " + DETAILS + FROM_CLASS + """
            WHERE ec.exam_id = :examId
                AND ec.class_id = :classId
                AND ec.school_id = :schoolId
            """;

    @Query(value = ONE_CLASS, nativeQuery = true)
    Optional<ExamClassProjection> findClass(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId,
            @Param("classId") Long classId
    );


    // The same, for saving. Two changes of one class wait for each other, so no mark can
    // be saved after the lock.

    @Query(value = ONE_CLASS + "FOR UPDATE OF ec", nativeQuery = true)
    Optional<ExamClassProjection> lockClass(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId,
            @Param("classId") Long classId
    );


    // The head of the report cards, with a class ID or a student ID. For a student it is
    // the class that has their result, or else the class they are in now.

    @Query(value = "SELECT " + DETAILS + """
                ,
                s.school_name AS schoolName,
                s.board AS schoolBoard,
                s.address_line1 AS addressLine1,
                s.address_line2 AS addressLine2,
                s.city,
                s.state,
                s.pincode,
                s.contact_number AS contactNumber,
                CAST((
                    SELECT JSON_ARRAYAGG(JSON_OBJECT(
                        'grade', g.grade_name,
                        'minPercentage', g.min_percentage))
                    FROM grade_ranges g
                    WHERE g.academic_year_id = y.id
                ) AS CHAR) AS grades
            """ + FROM_CLASS + """
            INNER JOIN schools s
                ON s.id = ec.school_id
            WHERE ec.exam_id = :examId
                AND ec.school_id = :schoolId
                AND (:classId IS NULL OR ec.class_id = :classId)
                AND (:studentId IS NULL
                    OR :studentId MEMBER OF (ec.student_ids)
                    OR EXISTS(
                        SELECT 1
                        FROM student_academic_mapping m
                        WHERE m.student_id = :studentId
                            AND m.academic_year_id = e.academic_year_id
                            AND m.class_id = ec.class_id
                    ))
            ORDER BY COALESCE(:studentId MEMBER OF (ec.student_ids), 0) DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<ExamResultHeaderProjection> findResultHeader(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("studentId") Long studentId
    );


    // The subjects of the class: all active ones, and those that are part of the exam. A
    // subject teacher gets only their own.

    @Query(value = """
            SELECT
                b.id AS subjectId,
                b.subject_name AS subjectName,
                b.subject_code AS subjectCode,
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.status AS teacherStatus,
                x.id AS examSubjectId,
                x.theory_max_marks AS theoryMaxMarks,
                x.theory_passing_marks AS theoryPassingMarks,
                x.practical_max_marks AS practicalMaxMarks,
                x.practical_passing_marks AS practicalPassingMarks,
                COUNT(roster.student_id) AS students,
                COALESCE(SUM(
            """ + ExamMarkRepository.COMPLETE + """
                ), 0) AS entered
            FROM exam_classes ec
            INNER JOIN exams e
                ON e.id = ec.exam_id
            INNER JOIN subjects b
                ON b.class_id = ec.class_id
            LEFT JOIN users u
                ON u.id = b.teacher_id
            LEFT JOIN exam_subjects x
                ON x.exam_id = ec.exam_id
                AND x.subject_id = b.id
            """ + ExamMarkRepository.ROSTER + """
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
                AND mk.student_id = roster.student_id
            WHERE ec.exam_id = :examId
                AND ec.class_id = :classId
                AND (b.status = 'ACTIVE' OR x.id IS NOT NULL)
                AND (:teacherId IS NULL OR b.teacher_id = :teacherId)
            GROUP BY b.id, x.id
            ORDER BY b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<ExamSubjectProjection> findSubjects(
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("teacherId") Long teacherId
    );


    // The active classes of the year. Fewer rows than asked for means that one of them
    // is not an active class of this year and school.

    @Modifying
    @Query(value = """
            INSERT INTO exam_classes (
                exam_id,
                class_id,
                school_id,
                status,
                created_by,
                created_at
            )
            SELECT
                :examId,
                c.id,
                c.school_id,
                'OPEN',
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM school_classes c
            WHERE c.academic_year_id = :yearId
                AND c.school_id = :schoolId
                AND c.status = 'ACTIVE'
                AND (:everyClass = TRUE OR c.id IN (:classIds))
            ORDER BY c.id
            """, nativeQuery = true)
    int addClasses(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId,
            @Param("yearId") Long yearId,
            @Param("everyClass") boolean everyClass,
            @Param("classIds") Collection<Long> classIds,
            @Param("userId") Long userId
    );


    @Query(value = """
            SELECT class_id
            FROM exam_classes
            WHERE exam_id = :examId
            ORDER BY class_id
            FOR UPDATE
            """, nativeQuery = true)
    List<Long> lockClasses(@Param("examId") Long examId);


    // The names of the classes that already have marks in this exam

    @Query(value = """
            SELECT CONCAT_WS(' ', c.class_name, c.section_name)
            FROM school_classes c
            WHERE c.id IN (:classIds)
                AND EXISTS(
                    SELECT 1
                    FROM exam_subjects x
                    INNER JOIN exam_marks mk
                        ON mk.exam_subject_id = x.id
                    WHERE x.exam_id = :examId
                        AND x.class_id = c.id
                )
            ORDER BY c.display_order, c.class_name, c.section_name
            """, nativeQuery = true)
    List<String> findClassesWithMarks(
            @Param("examId") Long examId,
            @Param("classIds") Collection<Long> classIds
    );


    @Modifying
    @Query(value = """
            DELETE FROM exam_subjects
            WHERE exam_id = :examId
                AND class_id IN (:classIds)
            """, nativeQuery = true)
    int deleteSubjectsOfClasses(
            @Param("examId") Long examId,
            @Param("classIds") Collection<Long> classIds
    );


    @Modifying
    @Query(value = """
            DELETE FROM exam_classes
            WHERE exam_id = :examId
                AND class_id IN (:classIds)
            """, nativeQuery = true)
    int deleteClasses(
            @Param("examId") Long examId,
            @Param("classIds") Collection<Long> classIds
    );


    @Modifying
    @Query(value = """
            UPDATE exam_classes
            SET status = 'LOCKED',
                student_ids = :studentIds,
                locked_by = :userId,
                locked_at = CURRENT_TIMESTAMP(6)
            WHERE exam_id = :examId
                AND class_id = :classId
            """, nativeQuery = true)
    int saveLock(
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("studentIds") String studentIds,
            @Param("userId") Long userId
    );


    // student_ids stays, so that a student who left the class since then is not lost

    @Modifying
    @Query(value = """
            UPDATE exam_classes
            SET status = 'OPEN',
                reopened_by = :userId,
                reopened_at = CURRENT_TIMESTAMP(6)
            WHERE exam_id = :examId
                AND class_id = :classId
            """, nativeQuery = true)
    int reopen(
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("userId") Long userId
    );
}
