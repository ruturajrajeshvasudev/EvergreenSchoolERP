package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.StudentGuardian;
import com.example.evergreenschool.repository.projection.GuardianProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * This table has no school_id. Call these methods only after the student was found
 * in, or added to, the caller's school.
 *
 * <p>All guardians of a request are saved together: they arrive as one JSON list,
 * which MySQL reads like a table. So there is no query per guardian.
 */
public interface StudentGuardianRepository
        extends Repository<StudentGuardian, Long> {

    @Query(value = """
            SELECT
                id,
                guardian_name AS guardianName,
                relationship,
                mobile,
                email,
                occupation,
                is_primary_contact AS primaryContact
            FROM student_guardians
            WHERE student_id = :studentId
                AND status = 'ACTIVE'
            ORDER BY is_primary_contact DESC, id
            """, nativeQuery = true)
    List<GuardianProjection> findActive(
            @Param("studentId") Long studentId
    );


    // Adds the guardians of the list that have no ID yet

    @Modifying
    @Query(value = """
            INSERT INTO student_guardians (
                student_id,
                guardian_name,
                relationship,
                mobile,
                email,
                occupation,
                is_primary_contact,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :studentId,
                sent.guardian_name,
                sent.relationship,
                sent.mobile,
                sent.email,
                sent.occupation,
                sent.is_primary_contact,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:guardians, '$[*]' COLUMNS (
                position FOR ORDINALITY,
                id BIGINT PATH '$.id',
                guardian_name VARCHAR(150) PATH '$.guardianName',
                relationship VARCHAR(20) PATH '$.relationship',
                mobile VARCHAR(20) PATH '$.mobile',
                email VARCHAR(150) PATH '$.email',
                occupation VARCHAR(100) PATH '$.occupation',
                is_primary_contact BOOLEAN PATH '$.isPrimaryContact'
            )) sent
            WHERE sent.id IS NULL
            ORDER BY sent.position
            """, nativeQuery = true)
    int addNew(
            @Param("studentId") Long studentId,
            @Param("guardians") String guardians,
            @Param("userId") Long userId
    );


    // Returns how many were found. An ID of another student is not found.

    @Modifying
    @Query(value = """
            UPDATE student_guardians g
            INNER JOIN JSON_TABLE(:guardians, '$[*]' COLUMNS (
                id BIGINT PATH '$.id',
                guardian_name VARCHAR(150) PATH '$.guardianName',
                relationship VARCHAR(20) PATH '$.relationship',
                mobile VARCHAR(20) PATH '$.mobile',
                email VARCHAR(150) PATH '$.email',
                occupation VARCHAR(100) PATH '$.occupation',
                is_primary_contact BOOLEAN PATH '$.isPrimaryContact'
            )) sent
                ON sent.id = g.id
            SET
                g.guardian_name = sent.guardian_name,
                g.relationship = sent.relationship,
                g.mobile = sent.mobile,
                g.email = sent.email,
                g.occupation = sent.occupation,
                g.is_primary_contact = sent.is_primary_contact,
                g.modified_by = :userId,
                g.updated_at = CURRENT_TIMESTAMP(6)
            WHERE g.student_id = :studentId
                AND g.status = 'ACTIVE'
            """, nativeQuery = true)
    int updateExisting(
            @Param("studentId") Long studentId,
            @Param("guardians") String guardians,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE student_guardians
            SET
                status = 'INACTIVE',
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE student_id = :studentId
                AND status = 'ACTIVE'
                AND id NOT IN (:keptIds)
            """, nativeQuery = true)
    int deactivateOthers(
            @Param("studentId") Long studentId,
            @Param("keptIds") Collection<Long> keptIds,
            @Param("userId") Long userId
    );
}
