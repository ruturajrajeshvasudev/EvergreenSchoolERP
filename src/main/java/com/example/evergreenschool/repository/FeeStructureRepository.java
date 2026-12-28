package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.FeeStructure;
import com.example.evergreenschool.repository.projection.FeeClassStateProjection;
import com.example.evergreenschool.repository.projection.FeeStructureProjection;
import com.example.evergreenschool.repository.projection.FeeStructureStateProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * All fees of a request are saved together: they arrive as one JSON list, which MySQL
 * reads like a table. So there is no query per fee or per class.
 */
public interface FeeStructureRepository
        extends Repository<FeeStructure, Long> {

    // One row per active class, structure and fee. No rows means that the year does not
    // exist. A year without classes gives one row with a null class ID.

    @Query(value = """
            SELECT
                c.id AS classId,
                c.class_name AS className,
                c.section_name AS sectionName,
                f.id AS structureId,
                f.structure_name AS structureName,
                f.status,
                t.id AS feeTypeId,
                t.fee_name AS feeName,
                t.charge_frequency AS chargeFrequency,
                i.amount,
                i.due_date AS dueDate
            FROM academic_years y
            LEFT JOIN school_classes c
                ON c.academic_year_id = y.id
                AND c.status = 'ACTIVE'
            LEFT JOIN fee_structures f
                ON f.class_id = c.id
            LEFT JOIN fee_structure_items i
                ON i.fee_structure_id = f.id
                AND i.status = 'ACTIVE'
            LEFT JOIN fee_types t
                ON t.id = i.fee_type_id
            WHERE y.school_id = :schoolId
                AND ((:yearId IS NULL AND y.status = 'CURRENT') OR y.id = :yearId)
            ORDER BY c.display_order, c.class_name, c.section_name, c.id, f.id, i.id
            """, nativeQuery = true)
    List<FeeStructureProjection> findByYear(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId
    );


    // One structure per class. Skips a class that is inactive, in an archived year or
    // of another school, so the caller must check the number.

    @Modifying
    @Query(value = """
            INSERT INTO fee_structures (
                school_id,
                class_id,
                structure_name,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                c.school_id,
                c.id,
                :structureName,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE c.id IN (:classIds)
                AND c.school_id = :schoolId
                AND c.status = 'ACTIVE'
                AND y.status <> 'ARCHIVED'
            """, nativeQuery = true)
    int createForClasses(
            @Param("schoolId") Long schoolId,
            @Param("classIds") Collection<Long> classIds,
            @Param("structureName") String structureName,
            @Param("userId") Long userId
    );


    // The fees of the structures that were just created

    @Modifying
    @Query(value = """
            INSERT INTO fee_structure_items (
                fee_structure_id,
                fee_type_id,
                amount,
                due_date,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                f.id,
                t.id,
                sent.amount,
                sent.due_date,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:fees, '$[*]' COLUMNS (
                position FOR ORDINALITY,
                fee_type_id BIGINT PATH '$.feeTypeId',
                amount DECIMAL(12, 2) PATH '$.amount',
                due_date DATE PATH '$.dueDate'
            )) sent
            INNER JOIN fee_types t
                ON t.id = sent.fee_type_id
                AND t.school_id = :schoolId
                AND t.status = 'ACTIVE'
            INNER JOIN fee_structures f
                ON f.class_id IN (:classIds)
                AND f.structure_name = :structureName
            ORDER BY f.id, sent.position
            """, nativeQuery = true)
    int addFeesToNew(
            @Param("schoolId") Long schoolId,
            @Param("classIds") Collection<Long> classIds,
            @Param("structureName") String structureName,
            @Param("fees") String fees,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved

    @Query(value = """
            SELECT
                y.id AS academicYearId,
                y.status AS yearStatus,
                c.status AS classStatus
            FROM school_classes c
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE c.id IN (:classIds)
                AND c.school_id = :schoolId
            """, nativeQuery = true)
    List<FeeClassStateProjection> findClassStates(
            @Param("schoolId") Long schoolId,
            @Param("classIds") Collection<Long> classIds
    );


    // Also makes another update, or an assignment, of the same structure wait

    @Modifying
    @Query(value = """
            UPDATE fee_structures f
            INNER JOIN school_classes c
                ON c.id = f.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            SET
                f.structure_name = :structureName,
                f.status = :status,
                f.modified_by = :userId,
                f.updated_at = CURRENT_TIMESTAMP(6)
            WHERE f.id = :structureId
                AND f.school_id = :schoolId
                AND y.status <> 'ARCHIVED'
            """, nativeQuery = true)
    int update(
            @Param("schoolId") Long schoolId,
            @Param("structureId") Long structureId,
            @Param("structureName") String structureName,
            @Param("status") String status,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE fee_structure_items
            SET
                status = 'INACTIVE',
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE fee_structure_id = :structureId
                AND status = 'ACTIVE'
                AND fee_type_id NOT IN (:keptTypeIds)
            """, nativeQuery = true)
    int deactivateOtherFees(
            @Param("structureId") Long structureId,
            @Param("keptTypeIds") Collection<Long> keptTypeIds,
            @Param("userId") Long userId
    );


    // Adds a fee, changes it, or brings back one that was taken out

    @Modifying
    @Query(value = """
            INSERT INTO fee_structure_items (
                fee_structure_id,
                fee_type_id,
                amount,
                due_date,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                :structureId,
                sent.fee_type_id,
                sent.amount,
                sent.due_date,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:fees, '$[*]' COLUMNS (
                position FOR ORDINALITY,
                fee_type_id BIGINT PATH '$.feeTypeId',
                amount DECIMAL(12, 2) PATH '$.amount',
                due_date DATE PATH '$.dueDate'
            )) sent
            ORDER BY sent.position
            ON DUPLICATE KEY UPDATE
                amount = sent.amount,
                due_date = sent.due_date,
                status = 'ACTIVE',
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int saveFees(
            @Param("structureId") Long structureId,
            @Param("fees") String fees,
            @Param("userId") Long userId
    );


    // With the lock, nobody can change the structure while it is assigned

    String STATE = """
            SELECT
                y.id AS academicYearId,
                c.id AS classId,
                y.status AS yearStatus,
                c.status AS classStatus,
                f.status
            FROM fee_structures f
            INNER JOIN school_classes c
                ON c.id = f.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            WHERE f.id = :structureId
                AND f.school_id = :schoolId
            """;

    @Query(value = STATE, nativeQuery = true)
    Optional<FeeStructureStateProjection> findState(
            @Param("schoolId") Long schoolId,
            @Param("structureId") Long structureId
    );

    @Query(value = STATE + "FOR UPDATE OF f", nativeQuery = true)
    Optional<FeeStructureStateProjection> findStateAndLock(
            @Param("schoolId") Long schoolId,
            @Param("structureId") Long structureId
    );
}
