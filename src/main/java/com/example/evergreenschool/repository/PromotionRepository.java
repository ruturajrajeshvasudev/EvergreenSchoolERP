package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.SchoolClass;
import com.example.evergreenschool.repository.projection.NextClassProjection;
import com.example.evergreenschool.repository.projection.PromotionClassProjection;
import com.example.evergreenschool.repository.projection.PromotionStudentProjection;
import com.example.evergreenschool.repository.projection.PromotionSummaryProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromotionRepository
        extends Repository<SchoolClass, Long> {

    // The year that starts next after year y, whatever its status is

    String NEXT_YEAR = """
            LEFT JOIN academic_years ny
                ON ny.id = (
                    SELECT later.id
                    FROM academic_years later
                    WHERE later.school_id = y.school_id
                        AND later.start_date > y.start_date
                    ORDER BY later.start_date
                    LIMIT 1
                )
            """;

    String ONE_CLASS = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                y.id AS academicYearId,
                y.year_name AS yearName,
                y.status AS yearStatus,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping sm
                    INNER JOIN modules md
                        ON md.id = sm.module_id
                    WHERE sm.school_id = c.school_id
                        AND sm.status = 'ACTIVE'
                        AND md.module_key = 'STUDENT_MGMT'
                        AND md.status = 'ACTIVE'
                ) AS studentsEnabled,
                ct.id AS classTeacherId,
                ct.employee_code AS employeeCode,
                ct.first_name AS firstName,
                ct.last_name AS lastName,
                ct.status AS teacherStatus,
                c.promotion_status AS promotionStatus,
                c.promotion_requested_at AS requestedAt,
                rb.first_name AS requestedByFirstName,
                rb.last_name AS requestedByLastName,
                c.promotion_decided_at AS decidedAt,
                db.first_name AS decidedByFirstName,
                db.last_name AS decidedByLastName,
                c.promotion_note AS note,
                ny.id AS nextYearId,
                ny.year_name AS nextYearName,
                ny.status AS nextYearStatus,
                le.id AS examId,
                le.exam_name AS examName,
                le.end_date AS examEndDate,
                (
                    SELECT COUNT(*)
                    FROM exam_classes oc
                    INNER JOIN exams oe
                        ON oe.id = oc.exam_id
                    WHERE oc.class_id = c.id
                        AND oc.status = 'OPEN'
                        AND oe.status = 'OPEN'
                ) AS openExams
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            """ + NEXT_YEAR + """
            LEFT JOIN users ct
                ON ct.id = c.class_teacher_id
            LEFT JOIN users rb
                ON rb.id = c.promotion_requested_by
            LEFT JOIN users db
                ON db.id = c.promotion_decided_by
            LEFT JOIN exams le
                ON le.id = (
                    SELECT e.id
                    FROM exam_classes ec
                    INNER JOIN exams e
                        ON e.id = ec.exam_id
                    WHERE ec.class_id = c.id
                        AND ec.status = 'LOCKED'
                    ORDER BY e.end_date DESC, e.id DESC
                    LIMIT 1
                )
            WHERE c.id = :classId
                AND c.school_id = :schoolId
            """;

    @Query(value = ONE_CLASS, nativeQuery = true)
    Optional<PromotionClassProjection> findClass(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId
    );


    // Only the lock, before the class is read. Two changes of one class wait for each
    // other, and the second one then reads what the first one saved.

    @Query(value = """
            SELECT id
            FROM school_classes
            WHERE id = :classId
                AND school_id = :schoolId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<Long> lockClass(
            @Param("schoolId") Long schoolId,
            @Param("classId") Long classId
    );


    // The active students of the class. After the approval also those who left or passed
    // out with it, so that the screen still shows what was decided.

    String STUDENTS = """
            SELECT
                st.id AS studentId,
                st.admission_number AS admissionNumber,
                m.roll_number AS rollNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                m.promotion_decision AS decision,
                m.next_class_id AS nextClassId,
                nm.class_id AS newClassId
            FROM student_academic_mapping m
            INNER JOIN students st
                ON st.id = m.student_id
            LEFT JOIN student_academic_mapping nm
                ON nm.student_id = m.student_id
                AND nm.academic_year_id = :nextYearId
            WHERE m.class_id = :classId
                AND m.status = 'ACTIVE'
                AND (st.status = 'ACTIVE'
                    OR (:approved = TRUE AND m.promotion_decision IS NOT NULL))
            ORDER BY
                m.roll_number IS NULL,
                LENGTH(m.roll_number),
                m.roll_number,
                st.first_name,
                st.id
            """;

    @Query(value = STUDENTS, nativeQuery = true)
    List<PromotionStudentProjection> findStudents(
            @Param("classId") Long classId,
            @Param("nextYearId") Long nextYearId,
            @Param("approved") boolean approved
    );


    // The same, for saving. Nobody can change the class or the status of these students
    // until everything is saved.

    @Query(value = STUDENTS + "FOR UPDATE OF m, st", nativeQuery = true)
    List<PromotionStudentProjection> lockStudents(
            @Param("classId") Long classId,
            @Param("nextYearId") Long nextYearId,
            @Param("approved") boolean approved
    );


    // The active classes of the next year

    @Query(value = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                c.section_capacity AS capacity,
                (
                    SELECT COUNT(*)
                    FROM student_academic_mapping m
                    INNER JOIN students st
                        ON st.id = m.student_id
                    WHERE m.class_id = c.id
                        AND m.status = 'ACTIVE'
                        AND st.status = 'ACTIVE'
                ) AS students
            FROM school_classes c
            WHERE c.academic_year_id = :nextYearId
                AND c.status = 'ACTIVE'
            ORDER BY c.display_order, c.class_name, c.section_name
            """, nativeQuery = true)
    List<NextClassProjection> findNextClasses(@Param("nextYearId") Long nextYearId);


    // Every class of the year, for the Super Admin

    @Query(value = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                ct.id AS classTeacherId,
                ct.employee_code AS employeeCode,
                ct.first_name AS firstName,
                ct.last_name AS lastName,
                ct.status AS teacherStatus,
                c.promotion_status AS promotionStatus,
                c.promotion_requested_at AS requestedAt,
                c.promotion_decided_at AS decidedAt,
                COUNT(st.id) AS students,
                COUNT(IF(st.id IS NULL, NULL, nm.id)) AS alreadyInNewYear
            FROM academic_years y
            """ + NEXT_YEAR + """
            LEFT JOIN school_classes c
                ON c.academic_year_id = y.id
            LEFT JOIN users ct
                ON ct.id = c.class_teacher_id
            LEFT JOIN student_academic_mapping m
                ON m.class_id = c.id
                AND m.status = 'ACTIVE'
            LEFT JOIN students st
                ON st.id = m.student_id
                AND st.status = 'ACTIVE'
            LEFT JOIN student_academic_mapping nm
                ON nm.student_id = m.student_id
                AND nm.academic_year_id = ny.id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            GROUP BY c.id, ct.id
            HAVING c.id IS NULL OR MAX(c.status) = 'ACTIVE' OR COUNT(st.id) > 0
            ORDER BY MAX(c.display_order), c.class_name, c.section_name
            """, nativeQuery = true)
    List<PromotionSummaryProjection> findSummaries(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // What is decided for every student of the class, in one update. Whoever is not in the
    // list has no decision. updated_at stays, because the attendance and the exams use it
    // to see who changed class.

    @Modifying
    @Query(value = """
            UPDATE student_academic_mapping m
            LEFT JOIN JSON_TABLE(:decisions, '$[*]' COLUMNS (
                student_id BIGINT PATH '$.studentId',
                decision VARCHAR(20) PATH '$.decision',
                next_class_id BIGINT PATH '$.nextClassId'
            )) item
                ON item.student_id = m.student_id
            SET
                m.promotion_decision = item.decision,
                m.next_class_id = item.next_class_id
            WHERE m.class_id = :classId
            """, nativeQuery = true)
    int saveDecisions(
            @Param("classId") Long classId,
            @Param("decisions") String decisions
    );


    // The new class of everybody who stays in the school. The roll number is entered later.

    @Modifying
    @Query(value = """
            INSERT INTO student_academic_mapping (
                school_id,
                student_id,
                academic_year_id,
                class_id,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                m.school_id,
                m.student_id,
                c.academic_year_id,
                c.id,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM student_academic_mapping m
            INNER JOIN school_classes c
                ON c.id = m.next_class_id
                AND c.academic_year_id = :nextYearId
                AND c.status = 'ACTIVE'
            WHERE m.class_id = :classId
                AND m.promotion_decision IN ('PROMOTE', 'REPEAT')
            ORDER BY m.student_id
            """, nativeQuery = true)
    int addToNextYear(
            @Param("classId") Long classId,
            @Param("nextYearId") Long nextYearId,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE students st
            INNER JOIN student_academic_mapping m
                ON m.student_id = st.id
            SET
                st.status = IF(m.promotion_decision = 'LEFT', 'TRANSFERRED', 'PASSED_OUT'),
                st.modified_by = :userId,
                st.updated_at = CURRENT_TIMESTAMP(6)
            WHERE m.class_id = :classId
                AND m.promotion_decision IN ('LEFT', 'PASSED_OUT')
            """, nativeQuery = true)
    int closeStudents(
            @Param("classId") Long classId,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE school_classes
            SET
                promotion_status = 'REQUESTED',
                promotion_requested_by = :userId,
                promotion_requested_at = CURRENT_TIMESTAMP(6),
                promotion_decided_by = NULL,
                promotion_decided_at = NULL,
                promotion_note = NULL
            WHERE id = :classId
            """, nativeQuery = true)
    int saveRequest(
            @Param("classId") Long classId,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE school_classes
            SET
                promotion_status = :status,
                promotion_decided_by = :userId,
                promotion_decided_at = CURRENT_TIMESTAMP(6),
                promotion_note = :note
            WHERE id = :classId
            """, nativeQuery = true)
    int saveOutcome(
            @Param("classId") Long classId,
            @Param("status") String status,
            @Param("note") String note,
            @Param("userId") Long userId
    );
}
