package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.StudentFee;
import com.example.evergreenschool.repository.projection.EligibleStudentProjection;
import com.example.evergreenschool.repository.projection.StudentDuesProjection;
import com.example.evergreenschool.repository.projection.StudentFeeProjection;
import com.example.evergreenschool.repository.projection.StudentFeeStateProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface StudentFeeRepository
        extends Repository<StudentFee, Long> {

    // A yearly fee is found again in the second semester through the year label

    String SAME_FEE = """
            sf.student_id = st.id
                AND sf.fee_type_id = t.id
                AND sf.charge_period =
                    IF(t.charge_frequency = 'SEMESTER', y.year_name, y.year_label)
            """;


    // The active students of the class of a structure, and how many of its fees each
    // one already has. A cancelled fee counts, because it is not charged again.

    @Query(value = """
            SELECT
                st.id AS studentId,
                st.admission_number AS admissionNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                c.section_name AS sectionName,
                m.roll_number AS rollNumber,
                COUNT(i.id) AS feeCount,
                COUNT(sf.id) AS assignedCount
            FROM fee_structures f
            INNER JOIN school_classes c
                ON c.id = f.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            INNER JOIN student_academic_mapping m
                ON m.class_id = c.id
                AND m.status = 'ACTIVE'
            INNER JOIN students st
                ON st.id = m.student_id
                AND st.status = 'ACTIVE'
            INNER JOIN fee_structure_items i
                ON i.fee_structure_id = f.id
                AND i.status = 'ACTIVE'
            INNER JOIN fee_types t
                ON t.id = i.fee_type_id
            LEFT JOIN student_fees sf
                ON
            """ + SAME_FEE + """
            WHERE f.id = :structureId
                AND f.school_id = :schoolId
            GROUP BY st.id, c.id, m.id
            ORDER BY CHAR_LENGTH(m.roll_number), m.roll_number, st.first_name, st.id
            """, nativeQuery = true)
    List<EligibleStudentProjection> findEligibleStudents(
            @Param("schoolId") Long schoolId,
            @Param("structureId") Long structureId
    );


    // The selected students who may get fees of this class. Locks them in the order of
    // their IDs, so that two requests for the same student wait for each other.

    @Query(value = """
            SELECT STRAIGHT_JOIN st.id
            FROM students st
            INNER JOIN student_academic_mapping m
                ON m.student_id = st.id
                AND m.academic_year_id = :yearId
            WHERE st.id IN (:studentIds)
                AND st.school_id = :schoolId
                AND st.status = 'ACTIVE'
                AND m.class_id = :classId
                AND m.status = 'ACTIVE'
            ORDER BY st.id
            FOR UPDATE OF st
            """, nativeQuery = true)
    List<Long> lockEligible(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId,
            @Param("studentIds") Collection<Long> studentIds
    );


    // The fees of the structure that the selected students do not have yet

    String MISSING_FEES = """
            FROM fee_structures f
            INNER JOIN school_classes c
                ON c.id = f.class_id
            INNER JOIN academic_years y
                ON y.id = c.academic_year_id
            INNER JOIN fee_structure_items i
                ON i.fee_structure_id = f.id
                AND i.status = 'ACTIVE'
            INNER JOIN fee_types t
                ON t.id = i.fee_type_id
            INNER JOIN students st
                ON st.id IN (:studentIds)
            LEFT JOIN student_fees sf
                ON
            """ + SAME_FEE + """
            WHERE f.id = :structureId
                AND sf.id IS NULL
            """;

    @Query(value = "SELECT COUNT(DISTINCT st.id) " + MISSING_FEES, nativeQuery = true)
    int countStudentsToCharge(
            @Param("structureId") Long structureId,
            @Param("studentIds") Collection<Long> studentIds
    );

    @Modifying
    @Query(value = """
            INSERT INTO student_fees (
                school_id,
                student_id,
                academic_year_id,
                fee_structure_id,
                fee_type_id,
                charge_period,
                structure_amount,
                amount,
                paid_amount,
                due_date,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                f.school_id,
                st.id,
                y.id,
                f.id,
                t.id,
                IF(t.charge_frequency = 'SEMESTER', y.year_name, y.year_label),
                i.amount,
                i.amount,
                0,
                i.due_date,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            """ + MISSING_FEES + """
            ORDER BY st.id, i.id
            """, nativeQuery = true)
    int chargeMissing(
            @Param("structureId") Long structureId,
            @Param("studentIds") Collection<Long> studentIds,
            @Param("userId") Long userId
    );


    // New amounts for students who paid nothing and have no amount of their own

    @Modifying
    @Query(value = """
            UPDATE student_fees sf
            INNER JOIN fee_structure_items i
                ON i.fee_structure_id = sf.fee_structure_id
                AND i.fee_type_id = sf.fee_type_id
                AND i.status = 'ACTIVE'
            SET
                sf.structure_amount = i.amount,
                sf.amount = i.amount,
                sf.due_date = i.due_date,
                sf.modified_by = :userId,
                sf.updated_at = CURRENT_TIMESTAMP(6)
            WHERE sf.fee_structure_id = :structureId
                AND sf.status = 'ACTIVE'
                AND sf.paid_amount = 0
                AND sf.amount = sf.structure_amount
                AND (sf.amount <> i.amount OR sf.due_date <> i.due_date)
            """, nativeQuery = true)
    int updateUnpaid(
            @Param("structureId") Long structureId,
            @Param("userId") Long userId
    );


    // Per student: the fees of the selected year (found through the year label, so both
    // semesters together) and the unpaid fees of earlier years

    String STUDENT_DUES = StudentRepository.SELECTED_STUDENTS + """
            CROSS JOIN LATERAL (
                SELECT
                    COALESCE(SUM(IF(fy.year_label = y.year_label, sf.amount, 0)), 0) AS total,
                    COALESCE(SUM(IF(fy.year_label = y.year_label, sf.paid_amount, 0)), 0) AS paid,
                    COALESCE(SUM(IF(y.id IS NULL
                            OR (fy.year_label <> y.year_label AND fy.start_date < y.start_date),
                        sf.amount - sf.paid_amount, 0)), 0) AS previous_dues
                FROM student_fees sf
                INNER JOIN academic_years fy
                    ON fy.id = sf.academic_year_id
                WHERE sf.student_id = st.id
                    AND sf.status = 'ACTIVE'
            ) dues
            """ + StudentRepository.STUDENT_FILTERS + """
                AND (:onlyDue = FALSE OR dues.total - dues.paid + dues.previous_dues > 0)
            """;

    // The same dues as above. Nobody can pay more than the amount of a fee, so one
    // unpaid fee is enough and nothing has to be added up.

    String HAS_DUES = """
                AND (:onlyDue = FALSE OR EXISTS (
                    SELECT 1
                    FROM student_fees sf
                    INNER JOIN academic_years fy
                        ON fy.id = sf.academic_year_id
                    LEFT JOIN academic_years sel
                        ON sel.school_id = sf.school_id
                        AND ((:yearId IS NULL AND sel.status = 'CURRENT')
                            OR sel.id = :yearId)
                    WHERE sf.student_id = st.id
                        AND sf.status = 'ACTIVE'
                        AND sf.paid_amount < sf.amount
                        AND (sel.id IS NULL OR fy.year_label = sel.year_label
                            OR fy.start_date < sel.start_date)
                ))
            """;

    @Query(value = """
            SELECT
                st.id AS studentId,
                st.admission_number AS admissionNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                st.status,
                m.class_id AS classId,
                (SELECT c.class_name FROM school_classes c WHERE c.id = m.class_id) AS className,
                (SELECT c.section_name FROM school_classes c WHERE c.id = m.class_id) AS sectionName,
                dues.total AS totalAmount,
                dues.paid AS paidAmount,
                dues.previous_dues AS previousDues
            """ + STUDENT_DUES + """
            ORDER BY st.id DESC
            """,
            countQuery = StudentRepository.STUDENT_COUNT + HAS_DUES,
            nativeQuery = true)
    Page<StudentDuesProjection> findStudentDues(
            @Param("schoolId") Long schoolId,
            @Param("yearId") Long yearId,
            @Param("classId") Long classId,
            @Param("status") String status,
            @Param("search") String search,
            @Param("onlyDue") boolean onlyDue,
            Pageable pageable
    );


    // One row per fee, the newest year first. No rows means that the school does not
    // have this student. A student without fees gives one row with a null fee ID.

    @Query(value = """
            SELECT
                st.id AS studentId,
                st.admission_number AS admissionNumber,
                st.first_name AS firstName,
                st.middle_name AS middleName,
                st.last_name AS lastName,
                sf.id,
                sf.academic_year_id AS academicYearId,
                fy.year_name AS yearName,
                sf.charge_period AS chargePeriod,
                IF(fy.year_label <> y.year_label AND fy.start_date < y.start_date, 1, 0) AS previousYear,
                sf.fee_structure_id AS feeStructureId,
                sf.fee_type_id AS feeTypeId,
                t.fee_name AS feeName,
                sf.structure_amount AS structureAmount,
                sf.amount,
                sf.paid_amount AS paidAmount,
                sf.due_date AS dueDate,
                sf.note,
                sf.status
            FROM students st
            LEFT JOIN academic_years y
                ON y.school_id = st.school_id
                AND y.status = 'CURRENT'
            LEFT JOIN student_fees sf
                ON sf.student_id = st.id
            LEFT JOIN academic_years fy
                ON fy.id = sf.academic_year_id
            LEFT JOIN fee_types t
                ON t.id = sf.fee_type_id
            WHERE st.id = :studentId
                AND st.school_id = :schoolId
            ORDER BY fy.start_date DESC, sf.due_date, sf.id
            """, nativeQuery = true)
    List<StudentFeeProjection> findByStudent(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId
    );


    // Changes nothing if the amount would be less than what was paid, a fee with
    // payments would be cancelled, or the reason is missing

    @Modifying
    @Query(value = """
            UPDATE student_fees
            SET
                amount = :amount,
                due_date = :dueDate,
                status = :status,
                note = :note,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :studentFeeId
                AND school_id = :schoolId
                AND paid_amount <= :amount
                AND (:status = 'ACTIVE' OR paid_amount = 0)
                AND (:note IS NOT NULL OR (:status = 'ACTIVE' AND structure_amount = :amount))
            """, nativeQuery = true)
    int update(
            @Param("schoolId") Long schoolId,
            @Param("studentFeeId") Long studentFeeId,
            @Param("amount") BigDecimal amount,
            @Param("dueDate") LocalDate dueDate,
            @Param("status") String status,
            @Param("note") String note,
            @Param("userId") Long userId
    );


    // Used only to explain why nothing was saved

    @Query(value = """
            SELECT
                structure_amount AS structureAmount,
                amount,
                paid_amount AS paidAmount,
                status
            FROM student_fees
            WHERE id IN (:studentFeeIds)
                AND school_id = :schoolId
                AND (:studentId IS NULL OR student_id = :studentId)
            """, nativeQuery = true)
    List<StudentFeeStateProjection> findStates(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId,
            @Param("studentFeeIds") Collection<Long> studentFeeIds
    );


    // Skips a fee that is cancelled, of another student, or has a smaller balance, so
    // the caller must check the number. Two payments of one fee wait for each other.

    @Modifying
    @Query(value = """
            UPDATE student_fees sf
            INNER JOIN JSON_TABLE(:items, '$[*]' COLUMNS (
                student_fee_id BIGINT PATH '$.studentFeeId',
                amount DECIMAL(12, 2) PATH '$.amount'
            )) sent
                ON sent.student_fee_id = sf.id
            SET
                sf.paid_amount = sf.paid_amount + sent.amount,
                sf.modified_by = :userId,
                sf.updated_at = CURRENT_TIMESTAMP(6)
            WHERE sf.school_id = :schoolId
                AND sf.student_id = :studentId
                AND sf.status = 'ACTIVE'
                AND sf.paid_amount + sent.amount <= sf.amount
            """, nativeQuery = true)
    int addPayment(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId,
            @Param("items") String items,
            @Param("userId") Long userId
    );
}
