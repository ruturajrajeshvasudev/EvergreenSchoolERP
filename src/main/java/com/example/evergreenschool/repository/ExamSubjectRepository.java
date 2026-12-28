package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.ExamSubject;
import com.example.evergreenschool.repository.projection.ExamSubjectMarksProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ExamSubjectRepository
        extends Repository<ExamSubject, Long> {

    // The subjects that may be part of the exam: the active ones of the class, and those
    // that are part of it already

    @Query(value = """
            SELECT
                b.id AS subjectId,
                b.subject_name AS subjectName,
                x.id IS NOT NULL AS inExam,
                COUNT(mk.student_id) AS savedMarks,
                COALESCE(SUM(mk.theory_marks IS NOT NULL OR mk.theory_absent), 0) AS theoryEntries,
                COALESCE(SUM(mk.practical_marks IS NOT NULL OR mk.practical_absent), 0) AS practicalEntries,
                MAX(mk.theory_marks) AS highestTheory,
                MAX(mk.practical_marks) AS highestPractical
            FROM subjects b
            LEFT JOIN exam_subjects x
                ON x.subject_id = b.id
                AND x.exam_id = :examId
            LEFT JOIN exam_marks mk
                ON mk.exam_subject_id = x.id
            WHERE b.class_id = :classId
                AND (b.status = 'ACTIVE' OR x.id IS NOT NULL)
            GROUP BY b.id, x.id
            ORDER BY b.subject_name, b.subject_code
            """, nativeQuery = true)
    List<ExamSubjectMarksProjection> findSavedMarks(
            @Param("examId") Long examId,
            @Param("classId") Long classId
    );


    // All subjects in one insert. The caller must check them.

    @Modifying
    @Query(value = """
            INSERT INTO exam_subjects (
                school_id,
                exam_id,
                class_id,
                subject_id,
                theory_max_marks,
                theory_passing_marks,
                practical_max_marks,
                practical_passing_marks,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :schoolId,
                :examId,
                :classId,
                item.subject_id,
                item.theory_max,
                item.theory_passing,
                item.practical_max,
                item.practical_passing,
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:subjects, '$[*]' COLUMNS (
                subject_id BIGINT PATH '$.subjectId',
                theory_max DECIMAL(6, 2) PATH '$.theoryMaxMarks',
                theory_passing DECIMAL(6, 2) PATH '$.theoryPassingMarks',
                practical_max DECIMAL(6, 2) PATH '$.practicalMaxMarks',
                practical_passing DECIMAL(6, 2) PATH '$.practicalPassingMarks'
            )) item
            ON DUPLICATE KEY UPDATE
                theory_max_marks = item.theory_max,
                theory_passing_marks = item.theory_passing,
                practical_max_marks = item.practical_max,
                practical_passing_marks = item.practical_passing,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int saveSubjects(
            @Param("schoolId") Long schoolId,
            @Param("examId") Long examId,
            @Param("classId") Long classId,
            @Param("subjects") String subjects,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            DELETE mk
            FROM exam_marks mk
            INNER JOIN exam_subjects x
                ON x.id = mk.exam_subject_id
            WHERE x.exam_id = :examId
                AND x.subject_id IN (:subjectIds)
            """, nativeQuery = true)
    int deleteMarks(
            @Param("examId") Long examId,
            @Param("subjectIds") Collection<Long> subjectIds
    );


    @Modifying
    @Query(value = """
            DELETE FROM exam_subjects
            WHERE exam_id = :examId
                AND subject_id IN (:subjectIds)
            """, nativeQuery = true)
    int deleteSubjects(
            @Param("examId") Long examId,
            @Param("subjectIds") Collection<Long> subjectIds
    );


    // Marks of a part that the subject does not have any more

    @Modifying
    @Query(value = """
            UPDATE exam_marks mk
            INNER JOIN exam_subjects x
                ON x.id = mk.exam_subject_id
            SET
                mk.theory_marks = IF(x.theory_max_marks IS NULL, NULL, mk.theory_marks),
                mk.theory_absent = IF(x.theory_max_marks IS NULL, FALSE, mk.theory_absent),
                mk.practical_marks = IF(x.practical_max_marks IS NULL, NULL, mk.practical_marks),
                mk.practical_absent = IF(x.practical_max_marks IS NULL, FALSE, mk.practical_absent),
                mk.modified_by = :userId,
                mk.updated_at = CURRENT_TIMESTAMP(6)
            WHERE x.exam_id = :examId
                AND x.subject_id IN (:subjectIds)
            """, nativeQuery = true)
    int clearRemovedParts(
            @Param("examId") Long examId,
            @Param("subjectIds") Collection<Long> subjectIds,
            @Param("userId") Long userId
    );
}
