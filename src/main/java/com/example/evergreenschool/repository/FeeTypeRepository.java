package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.FeeType;
import com.example.evergreenschool.repository.projection.FeeTypeProjection;
import com.example.evergreenschool.repository.projection.FeeTypeStateProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FeeTypeRepository
        extends Repository<FeeType, Long> {

    @Query(value = """
            SELECT
                id,
                fee_name AS feeName,
                charge_frequency AS chargeFrequency,
                status
            FROM fee_types
            WHERE school_id = :schoolId
            ORDER BY fee_name
            """, nativeQuery = true)
    List<FeeTypeProjection> findAllBySchoolId(
            @Param("schoolId") Long schoolId
    );


    // Inserts nothing if the school does not exist

    @Modifying
    @Query(value = """
            INSERT INTO fee_types (
                school_id,
                fee_name,
                charge_frequency,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                s.id,
                :feeName,
                :chargeFrequency,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM schools s
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
            """, nativeQuery = true)
    int create(
            @Param("schoolId") Long schoolId,
            @Param("feeName") String feeName,
            @Param("chargeFrequency") String chargeFrequency,
            @Param("userId") Long userId
    );


    // An active amount in an active structure of a year that is not archived

    String IN_USE = """
            EXISTS (
                SELECT 1
                FROM fee_structure_items i
                INNER JOIN fee_structures f
                    ON f.id = i.fee_structure_id
                INNER JOIN school_classes c
                    ON c.id = f.class_id
                INNER JOIN academic_years y
                    ON y.id = c.academic_year_id
                WHERE i.fee_type_id = t.id
                    AND i.status = 'ACTIVE'
                    AND f.status = 'ACTIVE'
                    AND y.status <> 'ARCHIVED'
            )
            """;

    // Changes nothing if a fee type that is in use would become inactive, or if the
    // frequency would change after a student was charged

    @Modifying
    @Query(value = """
            UPDATE fee_types t
            SET
                t.fee_name = :feeName,
                t.charge_frequency = :chargeFrequency,
                t.status = :status,
                t.modified_by = :userId,
                t.updated_at = CURRENT_TIMESTAMP(6)
            WHERE t.id = :typeId
                AND t.school_id = :schoolId
                AND (t.charge_frequency = :chargeFrequency OR NOT EXISTS (
                    SELECT 1
                    FROM student_fees sf
                    WHERE sf.fee_type_id = t.id
                ))
                AND (:status = 'ACTIVE' OR NOT
            """ + IN_USE + ")", nativeQuery = true)
    int update(
            @Param("schoolId") Long schoolId,
            @Param("typeId") Long typeId,
            @Param("feeName") String feeName,
            @Param("chargeFrequency") String chargeFrequency,
            @Param("status") String status,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved

    @Query(value = "SELECT t.charge_frequency AS chargeFrequency, " + IN_USE + """
             AS inUse
            FROM fee_types t
            WHERE t.id = :typeId
                AND t.school_id = :schoolId
            """, nativeQuery = true)
    Optional<FeeTypeStateProjection> findState(
            @Param("schoolId") Long schoolId,
            @Param("typeId") Long typeId
    );


    @Query(value = """
            SELECT COUNT(*)
            FROM fee_types
            WHERE id IN (:typeIds)
                AND school_id = :schoolId
                AND status = 'ACTIVE'
            """, nativeQuery = true)
    int countActive(
            @Param("schoolId") Long schoolId,
            @Param("typeIds") Collection<Long> typeIds
    );
}
