package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.ExamMark;
import com.example.evergreenschool.repository.projection.ExamMarkProjection;
import com.example.evergreenschool.repository.projection.ExamMissingProjection;
import com.example.evergreenschool.repository.projection.ExamResultProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ExamMarkRepository
        extends Repository<ExamMark, ExamMark.Key> {

    // Who belongs to the class in this exam. Needs exams e and exam_classes ec before it.
    // - Everybody who was in the class when it was locked, also if they left since.
    // - As long as it is not locked, also the active students of the class. Not who already
    //   has a result in another class of the exam. Only a student whose class row changed
    //   after the exam was made can have one, so MySQL looks that up only for them.

    String ROSTER = """
            LEFT JOIN LATERAL (
                SELECT saved_ids.student_id
                FROM JSON_TABLE(ec.student_ids, '$[*]'
                    COLUMNS (student_id BIGINT PATH '$')) saved_ids
                UNION
                SELECT m.student_id
                FROM student_academic_mapping m
                INNER JOIN students s
                    ON s.id = m.student_id
                WHERE ec.status = 'OPEN'
                    AND m.class_id = ec.class_id
                    AND m.status = 'ACTIVE'
                    AND s.status = 'ACTIVE'
                    AND NOT (
                        m.updated_at >= e.created_at
                        AND EXISTS(
                            SELECT 1
                            FROM exam_classes other
                            WHERE other.exam_id = ec.exam_id
                                AND other.class_id <> ec.class_id
                                AND m.student_id MEMBER OF (other.student_ids)
                        )
                    )
            ) roster
                ON TRUE
            """;

    // 1 if nothing is missing for this student in this subject. Needs exam_subjects x and
    // exam_marks mk.

    String COMPLETE = """
                    mk.not_applicable = TRUE
                    OR (mk.student_id IS NOT NULL
                        AND (x.theory_max_marks IS NULL
                            OR mk.theory_absent = TRUE
                            OR mk.theory_marks IS NOT NULL)
                        AND (x.practical_max_marks IS NULL
                            OR mk.practical_absent = TRUE
                            OR mk.practical_marks IS NOT NULL))
            """;

    String BY_ROLL_NUMBER = """
                sm.roll_number IS NULL,
                LENGTH(sm.roll_number),
                sm.roll_number,
                st.first_name,
                st.id
            """;


    // One subject with the marks of every student. No rows means that the class does not
    // have this subject.

    @Query(value = """
            SELECT
                b.id AS subjectId,
                b.subject_name AS subjectName,
                b.subject_code AS subjectCode,
                u.id AS teacherId,
                u.employee_code AS employeeCode,
                u.first_name AS teacherFirstName,
                u.last_name AS teacherLastName,
                u.status AS teacherStatus,
                x.id AS examSubjectId,
                st.id AS studentId,
                sm.roll_number AS rollNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                sb.first_name AS savedByFirstName,
                sb.last_name AS savedByLastName,
                mk.updated_at AS savedAt,
                x.theory_max_marks AS theoryMaxMarks,
                x.theory_passing_marks AS theoryPassingMarks,
                x.practical_max_marks AS practicalMaxMarks,
                x.practical_passing_marks AS practicalPassingMarks,
                mk.theory_marks AS theoryMarks,
                mk.theory_absent AS theoryAbsent,
                mk.practical_marks AS practicalMarks,
                mk.practical_absent AS practicalAbsent,
                mk.not_applicable AS notApplicable
            FROM exam_classes ec
            INNER JOIN exams e
                ON e.id = ec.exam_id
            INNER JOIN subjects b
                ON b.id = :subjectId
                AND b.class_id = ec.class_id
            LEFT JOIN users u
                ON u.id = b.teacher_id
            LEFT JOIN exam_subjects x
                ON x.exam_id = ec.exam_id
                AND x.subject_id = b.id
            """ + ROSTER + """
            LEFT JOIN students st
                ON st.id = roster.student_id
            LEFT JOIN student_academic_mapping sm
                ON sm.student_id = st.id
                AND sm.academic_year_id = e.academic_year_id
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
                AND mk.student_id = st.id
            LEFT JOIN users sb
                ON sb.id = mk.modified_by
            WHERE ec.exam_id = :examId
                AND ec.class_id = :classId
            ORDER BY
            """ + BY_ROLL_NUMBER, nativeQuery = true)
    List<ExamMarkProjection> findMarks(
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("subjectId") Long subjectId
    );


    // All marks of one subject in one insert. The caller must check the students and marks.

    @Modifying
    @Query(value = """
            INSERT INTO exam_marks (
                exam_subject_id,
                student_id,
                school_id,
                theory_marks,
                theory_absent,
                practical_marks,
                practical_absent,
                not_applicable,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :examSubjectId,
                item.student_id,
                :schoolId,
                item.theory,
                item.theory_absent,
                item.practical,
                item.practical_absent,
                item.not_applicable,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:marks, '$[*]' COLUMNS (
                student_id BIGINT PATH '$.studentId',
                theory DECIMAL(6, 2) PATH '$.theory',
                theory_absent BOOLEAN PATH '$.theoryAbsent',
                practical DECIMAL(6, 2) PATH '$.practical',
                practical_absent BOOLEAN PATH '$.practicalAbsent',
                not_applicable BOOLEAN PATH '$.notApplicable'
            )) item
            ORDER BY item.student_id
            ON DUPLICATE KEY UPDATE
                theory_marks = item.theory,
                theory_absent = item.theory_absent,
                practical_marks = item.practical,
                practical_absent = item.practical_absent,
                not_applicable = item.not_applicable,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int saveMarks(
            @Param("examSubjectId") Long examSubjectId,
            @Param("schoolId") Long schoolId,
            @Param("marks") String marks,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE FROM exam_marks
            WHERE exam_subject_id = :examSubjectId
                AND student_id IN (:studentIds)
            """, nativeQuery = true)
    int deleteMarks(
            @Param("examSubjectId") Long examSubjectId,
            @Param("studentIds") Collection<Long> studentIds
    );


    // Only the subjects of the exam: how many students still have something missing

    @Query(value = """
            SELECT
                MIN(b.subject_name) AS subjectName,
                COUNT(roster.student_id) AS students,
                COALESCE(SUM(roster.student_id IS NOT NULL AND NOT COALESCE((
            """ + COMPLETE + """
                ), 0)), 0) AS missing,
                CAST(JSON_ARRAYAGG(roster.student_id) AS CHAR) AS studentIds
            FROM exam_classes ec
            INNER JOIN exams e
                ON e.id = ec.exam_id
            INNER JOIN exam_subjects x
                ON x.exam_id = ec.exam_id
                AND x.class_id = ec.class_id
            INNER JOIN subjects b
                ON b.id = x.subject_id
            """ + ROSTER + """
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
                AND mk.student_id = roster.student_id
            WHERE ec.exam_id = :examId
                AND ec.class_id = :classId
            GROUP BY x.id
            ORDER BY subjectName, x.id
            """, nativeQuery = true)
    List<ExamMissingProjection> findMissing(
            @Param("examId") Long examId,
            @Param("classId") Long classId
    );


    // The results of a locked class, or of one student in it

    @Query(value = """
            SELECT
                st.id AS studentId,
                st.admission_number AS admissionNumber,
                sm.roll_number AS rollNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                st.gender,
                st.date_of_birth AS dateOfBirth,
                g.guardian_name AS guardianName,
                b.id AS subjectId,
                b.subject_name AS subjectName,
                b.subject_code AS subjectCode,
                x.theory_max_marks AS theoryMaxMarks,
                x.theory_passing_marks AS theoryPassingMarks,
                x.practical_max_marks AS practicalMaxMarks,
                x.practical_passing_marks AS practicalPassingMarks,
                mk.theory_marks AS theoryMarks,
                mk.theory_absent AS theoryAbsent,
                mk.practical_marks AS practicalMarks,
                mk.practical_absent AS practicalAbsent,
                mk.not_applicable AS notApplicable
            FROM exam_classes ec
            INNER JOIN exams e
                ON e.id = ec.exam_id
            INNER JOIN JSON_TABLE(ec.student_ids, '$[*]'
                COLUMNS (student_id BIGINT PATH '$')) ids
                ON (:studentId IS NULL OR ids.student_id = :studentId)
            INNER JOIN students st
                ON st.id = ids.student_id
            LEFT JOIN student_academic_mapping sm
                ON sm.student_id = st.id
                AND sm.academic_year_id = e.academic_year_id
            LEFT JOIN student_guardians g
                ON g.student_id = st.id
                AND g.is_primary_contact = TRUE
                AND g.status = 'ACTIVE'
            INNER JOIN exam_subjects x
                ON x.exam_id = ec.exam_id
                AND x.class_id = ec.class_id
            INNER JOIN subjects b
                ON b.id = x.subject_id
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
                AND mk.student_id = st.id
            WHERE ec.exam_id = :examId
                AND ec.class_id = :classId
            ORDER BY
            """ + BY_ROLL_NUMBER + ", b.subject_name, b.subject_code, b.id", nativeQuery = true)
    List<ExamResultProjection> findResults(
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("studentId") Long studentId
    );
}
