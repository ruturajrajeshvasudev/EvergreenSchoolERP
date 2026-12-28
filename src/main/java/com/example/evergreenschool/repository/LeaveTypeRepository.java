package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.LeaveType;
import com.example.evergreenschool.repository.projection.LeaveTypeProjection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface LeaveTypeRepository
        extends Repository<LeaveType, Long> {

    // The start of the leave year comes along, so that a balance needs no other query

    @Query(value = """
            SELECT
                t.id,
                t.type_name AS typeName,
                t.days_per_year AS daysPerYear,
                t.needs_hr_approval AS needsHrApproval,
                t.long_leave AS longLeave,
                t.paid,
                t.status,
                COALESCE(hs.leave_year_start_month, 4) AS leaveYearStartMonth
            FROM leave_types t
            LEFT JOIN hrms_settings hs
                ON hs.school_id = t.school_id
            WHERE t.school_id = :schoolId
            ORDER BY t.type_name
            """, nativeQuery = true)
    List<LeaveTypeProjection> findBySchool(@Param("schoolId") Long schoolId);


    // Inserts nothing if the school does not exist or is deleted

    @Modifying
    @Query(value = """
            INSERT INTO leave_types (
                school_id,
                type_name,
                days_per_year,
                needs_hr_approval,
                long_leave,
                paid,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                s.id,
                :typeName,
                :daysPerYear,
                :needsHrApproval,
                :longLeave,
                :paid,
                'ACTIVE',
                :userId,
                CURRENT_TIMESTAMP(6),
                :userId,
                CURRENT_TIMESTAMP(6)
            FROM schools s
            WHERE s.id = :schoolId
                AND s.deleted_at IS NULL
            """, nativeQuery = true)
    int createLeaveType(
            @Param("schoolId") Long schoolId,
            @Param("typeName") String typeName,
            @Param("daysPerYear") BigDecimal daysPerYear,
            @Param("needsHrApproval") boolean needsHrApproval,
            @Param("longLeave") boolean longLeave,
            @Param("paid") boolean paid,
            @Param("userId") Long userId
    );


    @Modifying
    @Query(value = """
            UPDATE leave_types
            SET
                type_name = :typeName,
                days_per_year = :daysPerYear,
                needs_hr_approval = :needsHrApproval,
                long_leave = :longLeave,
                paid = :paid,
                status = :status,
                modified_by = :userId,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :typeId
                AND school_id = :schoolId
            """, nativeQuery = true)
    int updateLeaveType(
            @Param("schoolId") Long schoolId,
            @Param("typeId") Long typeId,
            @Param("typeName") String typeName,
            @Param("daysPerYear") BigDecimal daysPerYear,
            @Param("needsHrApproval") boolean needsHrApproval,
            @Param("longLeave") boolean longLeave,
            @Param("paid") boolean paid,
            @Param("status") String status,
            @Param("userId") Long userId
    );
}
