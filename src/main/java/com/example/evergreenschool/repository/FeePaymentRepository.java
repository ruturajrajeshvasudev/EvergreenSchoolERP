package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.FeePayment;
import com.example.evergreenschool.repository.projection.FeePaymentProjection;
import com.example.evergreenschool.repository.projection.FeeReceiptProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface FeePaymentRepository
        extends Repository<FeePayment, Long> {

    // The next receipt number of the school. A second payment waits until the first one
    // is saved, so no number is used twice or left out.

    @Modifying
    @Query(value = """
            INSERT INTO fee_receipt_counters (school_id, last_number)
            VALUES (:schoolId, 1)
            ON DUPLICATE KEY UPDATE last_number = last_number + 1
            """, nativeQuery = true)
    void takeReceiptNumber(
            @Param("schoolId") Long schoolId
    );

    @Query(value = """
            SELECT last_number
            FROM fee_receipt_counters
            WHERE school_id = :schoolId
            """, nativeQuery = true)
    Long findReceiptNumber(
            @Param("schoolId") Long schoolId
    );


    // The payment belongs to the current academic year. Inserts nothing if there is none.

    @Modifying
    @Query(value = """
            INSERT INTO fee_payments (
                school_id,
                student_fee_id,
                academic_year_id,
                receipt_number,
                amount,
                payment_date,
                payment_mode,
                reference_number,
                created_by,
                created_at
            )
            SELECT
                :schoolId,
                sent.student_fee_id,
                y.id,
                :receiptNumber,
                sent.amount,
                :paymentDate,
                :paymentMode,
                :referenceNumber,
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM JSON_TABLE(:items, '$[*]' COLUMNS (
                student_fee_id BIGINT PATH '$.studentFeeId',
                amount DECIMAL(12, 2) PATH '$.amount'
            )) sent
            INNER JOIN academic_years y
                ON y.school_id = :schoolId
                AND y.status = 'CURRENT'
            """, nativeQuery = true)
    int create(
            @Param("schoolId") Long schoolId,
            @Param("receiptNumber") Long receiptNumber,
            @Param("paymentDate") LocalDate paymentDate,
            @Param("paymentMode") String paymentMode,
            @Param("referenceNumber") String referenceNumber,
            @Param("items") String items,
            @Param("userId") Long userId
    );


    @Query(value = """
            SELECT
                p.id,
                p.receipt_number AS receiptNumber,
                p.student_fee_id AS studentFeeId,
                t.fee_name AS feeName,
                sf.charge_period AS chargePeriod,
                p.academic_year_id AS academicYearId,
                y.year_name AS yearName,
                p.amount,
                p.payment_date AS paymentDate,
                p.payment_mode AS paymentMode,
                p.reference_number AS referenceNumber
            FROM student_fees sf
            INNER JOIN fee_payments p
                ON p.student_fee_id = sf.id
            INNER JOIN fee_types t
                ON t.id = sf.fee_type_id
            INNER JOIN academic_years y
                ON y.id = p.academic_year_id
            WHERE sf.student_id = :studentId
                AND sf.school_id = :schoolId
            ORDER BY p.id DESC
            """, nativeQuery = true)
    List<FeePaymentProjection> findByStudent(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId
    );


    // One row per receipt, the newest first. A receipt belongs to one student. Grouped
    // by the receipt number alone, MySQL follows the index and stops when the page is full.

    String RECEIPT_FILTERS = """
            WHERE p.school_id = :schoolId
                AND (:studentId IS NULL OR sf.student_id = :studentId)
                AND (:fromDate IS NULL OR p.payment_date >= :fromDate)
                AND (:toDate IS NULL OR p.payment_date <= :toDate)
            """;

    @Query(value = """
            SELECT
                p.receipt_number AS receiptNumber,
                ANY_VALUE(st.id) AS studentId,
                ANY_VALUE(st.admission_number) AS admissionNumber,
                ANY_VALUE(st.first_name) AS firstName,
                ANY_VALUE(st.middle_name) AS middleName,
                ANY_VALUE(st.last_name) AS lastName,
                SUM(p.amount) AS amount,
                GROUP_CONCAT(DISTINCT t.fee_name ORDER BY t.fee_name SEPARATOR ', ') AS feeNames,
                MIN(p.payment_date) AS paymentDate,
                MIN(p.payment_mode) AS paymentMode,
                MIN(p.reference_number) AS referenceNumber
            FROM fee_payments p
            INNER JOIN student_fees sf
                ON sf.id = p.student_fee_id
            INNER JOIN fee_types t
                ON t.id = sf.fee_type_id
            INNER JOIN students st
                ON st.id = sf.student_id
            """ + RECEIPT_FILTERS + """
            GROUP BY p.receipt_number
            ORDER BY p.receipt_number DESC
            """,
            countQuery = """
            SELECT COUNT(DISTINCT p.receipt_number)
            FROM fee_payments p
            WHERE p.school_id = :schoolId
                AND (:studentId IS NULL OR p.student_fee_id IN (
                    SELECT sf.id FROM student_fees sf WHERE sf.student_id = :studentId))
                AND (:fromDate IS NULL OR p.payment_date >= :fromDate)
                AND (:toDate IS NULL OR p.payment_date <= :toDate)
            """,
            nativeQuery = true)
    Page<FeeReceiptProjection> findReceipts(
            @Param("schoolId") Long schoolId,
            @Param("studentId") Long studentId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable
    );
}
