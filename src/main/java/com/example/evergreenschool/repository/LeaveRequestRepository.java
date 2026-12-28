package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.LeaveRequest;
import com.example.evergreenschool.repository.projection.ApprovedLeaveProjection;
import com.example.evergreenschool.repository.projection.LeaveApplicantProjection;
import com.example.evergreenschool.repository.projection.LeaveCheckProjection;
import com.example.evergreenschool.repository.projection.LeaveDecisionProjection;
import com.example.evergreenschool.repository.projection.LeaveRequestProjection;
import com.example.evergreenschool.repository.projection.LeaveUsageProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LeaveRequestRepository
        extends JpaRepository<LeaveRequest, Long> {

    String REQUEST = """
            SELECT
                lr.id,
                lr.user_id AS userId,
                e.employee_code AS employeeCode,
                e.first_name AS firstName,
                e.last_name AS lastName,
                lr.leave_type_id AS leaveTypeId,
                t.type_name AS leaveType,
                lr.start_date AS startDate,
                lr.end_date AS endDate,
                lr.half_day AS halfDay,
                lr.days,
                lr.reason,
                lr.needs_hr_approval AS needsHrApproval,
                lr.status,
                CONCAT(m.first_name, ' ', m.last_name) AS managerName,
                CONCAT(d.first_name, ' ', d.last_name) AS decidedByName,
                lr.decided_at AS decidedAt,
                lr.decision_note AS decisionNote,
                lr.created_at AS createdAt
            FROM leave_requests lr
            INNER JOIN users e
                ON e.id = lr.user_id
            INNER JOIN leave_types t
                ON t.id = lr.leave_type_id
            LEFT JOIN users m
                ON m.id = e.reporting_manager_id
            LEFT JOIN users d
                ON d.id = lr.decided_by
            """;

    String SCHOOL_FILTER = """
            WHERE lr.school_id = :schoolId
                AND lr.status IN (:statuses)
                AND (:userId IS NULL OR lr.user_id = :userId)
                AND (:fromDate IS NULL OR lr.end_date >= :fromDate)
                AND (:toDate IS NULL OR lr.start_date <= :toDate)
            """;

    // Nobody decides their own leave. A manager decides for the team, without any
    // role. HR decides after the manager, and instead of a missing or blocked one.
    String WAITING_FOR = """
            WHERE lr.school_id = :schoolId
                AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR')
                AND lr.user_id <> :userId
                AND e.status <> 'DELETED'
                AND (
                    (lr.status = 'PENDING_MANAGER' AND e.reporting_manager_id = :userId)
                    OR (:hr = TRUE AND lr.status = 'PENDING_HR')
                    OR (:hr = TRUE AND (m.id IS NULL OR m.status <> 'ACTIVE'))
                )
            """;


    // LISTS

    @Query(value = REQUEST + """
            WHERE lr.user_id = :userId
            ORDER BY lr.start_date DESC, lr.id DESC
            """,
            countQuery = """
                    SELECT COUNT(*) FROM leave_requests
                    WHERE user_id = :userId
                    """, nativeQuery = true)
    Page<LeaveRequestProjection> findByUser(
            @Param("userId") Long userId,
            Pageable pageable);


    @Query(value = REQUEST + SCHOOL_FILTER + """
            ORDER BY lr.start_date DESC, lr.id DESC
            """,
            countQuery = "SELECT COUNT(*) FROM leave_requests lr\n" + SCHOOL_FILTER,
            nativeQuery = true)
    Page<LeaveRequestProjection> findBySchool(
            @Param("schoolId") Long schoolId,
            @Param("statuses") Collection<String> statuses,
            @Param("userId") Long userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);


    // The oldest request first

    @Query(value = REQUEST + WAITING_FOR + """
            ORDER BY lr.id
            """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM leave_requests lr
                    INNER JOIN users e
                        ON e.id = lr.user_id
                    LEFT JOIN users m
                        ON m.id = e.reporting_manager_id
                    """ + WAITING_FOR,
            nativeQuery = true)
    Page<LeaveRequestProjection> findWaitingFor(
            @Param("schoolId") Long schoolId,
            @Param("userId") Long userId,
            @Param("hr") boolean hr,
            Pageable pageable);


    // BALANCE

    @Query(value = """
            SELECT
                user_id AS userId,
                leave_type_id AS leaveTypeId,
                SUM(IF(status = 'APPROVED', days, 0)) AS approvedDays,
                SUM(IF(status = 'APPROVED', 0, days)) AS pendingDays
            FROM leave_requests
            WHERE user_id IN (:userIds)
                AND start_date BETWEEN :yearStart AND :yearEnd
                AND status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
            GROUP BY user_id, leave_type_id
            """, nativeQuery = true)
    List<LeaveUsageProjection> findUsage(
            @Param("userIds") Collection<Long> userIds,
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd);


    // APPLY

    // Must be the first query of the transaction. Two requests of the same employee
    // then wait for each other, and cannot both use the last day.
    // The lock on the school keeps its holidays from changing meanwhile.

    @Query(value = """
            SELECT
                u.school_id AS schoolId,
                u.reporting_manager_id AS reportingManagerId,
                u.joining_date AS joiningDate,
                u.relieving_date AS relievingDate
            FROM users u
            INNER JOIN schools s
                ON s.id = u.school_id
            WHERE u.id = :userId
                AND u.school_id = :schoolId
                AND u.status <> 'DELETED'
            FOR UPDATE OF u
            FOR SHARE OF s
            """, nativeQuery = true)
    Optional<LeaveApplicantProjection> lockApplicant(
            @Param("userId") Long userId,
            @Param("schoolId") Long schoolId);


    // Empty means that the school has no such active leave type

    @Query(value = """
            SELECT
                t.type_name AS typeName,
                t.days_per_year AS daysPerYear,
                t.needs_hr_approval AS needsHrApproval,
                t.long_leave AS longLeave,
                (
                    SELECT COALESCE(SUM(lr.days), 0)
                    FROM leave_requests lr
                    WHERE lr.user_id = :userId
                        AND lr.leave_type_id = t.id
                        AND lr.start_date BETWEEN :yearStart AND :yearEnd
                        AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                ) AS usedDays,
                EXISTS(
                    SELECT 1
                    FROM leave_requests lr
                    WHERE lr.user_id = :userId
                        AND lr.start_date <= :endDate
                        AND lr.end_date >= :startDate
                        AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                ) AS overlapping,
                EXISTS(
                    SELECT 1
                    FROM staff_attendance sa
                    WHERE sa.user_id = :userId
                        AND sa.attendance_date BETWEEN :startDate AND :endDate
                        AND sa.status IN ('PRESENT', 'HALF_DAY')
                ) AS markedPresent,
                EXISTS(
                    SELECT 1
                    FROM users m
                    WHERE m.id = :managerId
                        AND m.status = 'ACTIVE'
                ) AS managerActive
            FROM leave_types t
            WHERE t.id = :typeId
                AND t.school_id = :schoolId
                AND t.status = 'ACTIVE'
            """, nativeQuery = true)
    Optional<LeaveCheckProjection> checkLeave(
            @Param("schoolId") Long schoolId,
            @Param("userId") Long userId,
            @Param("managerId") Long managerId,
            @Param("typeId") Long typeId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd);


    // DECIDE AND CANCEL

    // The lock makes two people who decide at the same moment wait for each other.
    // A null schoolId means any school, and only the IT admin may pass that.

    @Query(value = """
            SELECT
                lr.user_id AS userId,
                lr.school_id AS schoolId,
                lr.start_date AS startDate,
                lr.status,
                lr.needs_hr_approval AS needsHrApproval,
                m.id AS activeManagerId,
                (
                    lr.half_day = FALSE
                    AND EXISTS(
                        SELECT 1
                        FROM staff_attendance sa
                        WHERE sa.user_id = lr.user_id
                            AND sa.attendance_date BETWEEN lr.start_date AND lr.end_date
                            AND sa.status IN ('PRESENT', 'HALF_DAY')
                    )
                ) AS markedPresent
            FROM leave_requests lr
            INNER JOIN users e
                ON e.id = lr.user_id
            LEFT JOIN users m
                ON m.id = e.reporting_manager_id
                AND m.status = 'ACTIVE'
            WHERE lr.id = :leaveId
                AND (:schoolId IS NULL OR lr.school_id = :schoolId)
            FOR UPDATE OF lr
            """, nativeQuery = true)
    Optional<LeaveDecisionProjection> lockForDecision(
            @Param("leaveId") Long leaveId,
            @Param("schoolId") Long schoolId);


    @Modifying
    @Query(value = """
            UPDATE leave_requests
            SET
                status = 'PENDING_HR',
                manager_approved_by = :userId,
                manager_approved_at = CURRENT_TIMESTAMP(6),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :leaveId
            """, nativeQuery = true)
    int passToHr(
            @Param("leaveId") Long leaveId,
            @Param("userId") Long userId);


    @Modifying
    @Query(value = """
            UPDATE leave_requests
            SET
                status = :status,
                decided_by = :userId,
                decided_at = CURRENT_TIMESTAMP(6),
                decision_note = COALESCE(:note, decision_note),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :leaveId
            """, nativeQuery = true)
    int close(
            @Param("leaveId") Long leaveId,
            @Param("status") String status,
            @Param("note") String note,
            @Param("userId") Long userId);


    // ATTENDANCE

    @Query(value = """
            SELECT
                lr.user_id AS userId,
                t.type_name AS leaveType,
                lr.start_date AS startDate,
                lr.end_date AS endDate,
                lr.half_day AS halfDay
            FROM leave_requests lr
            INNER JOIN leave_types t
                ON t.id = lr.leave_type_id
            WHERE lr.user_id IN (:userIds)
                AND lr.status = 'APPROVED'
                AND lr.start_date <= :toDate
                AND lr.end_date >= :fromDate
            """, nativeQuery = true)
    List<ApprovedLeaveProjection> findApproved(
            @Param("userIds") Collection<Long> userIds,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);
}
