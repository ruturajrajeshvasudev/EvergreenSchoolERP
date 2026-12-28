package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.StaffAttendance;
import com.example.evergreenschool.repository.projection.AttendanceMarkProjection;
import com.example.evergreenschool.repository.projection.AttendanceSheetProjection;
import com.example.evergreenschool.repository.projection.EmployeeProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StaffAttendanceRepository
        extends Repository<StaffAttendance, Long> {

    // Employees who worked at the school for at least one day of the period. A blocked
    // user only cannot log in, and is still an employee.
    String WORKING = """
            WHERE u.school_id = :schoolId
                AND u.status <> 'DELETED'
                AND (u.joining_date IS NULL OR u.joining_date <= :toDate)
                AND (
                    u.relieving_date >= :fromDate
                    OR (
                        u.relieving_date IS NULL
                        AND COALESCE(u.employment_status, 'ACTIVE')
                            IN ('ACTIVE', 'ON_LEAVE', 'NOTICE_PERIOD')
                    )
                )
            """;

    String EMPLOYEE = """
            SELECT
                u.id,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.department,
                u.designation,
                u.staff_type AS staffType,
                u.joining_date AS joiningDate,
                u.relieving_date AS relievingDate
            FROM users u
            """;

    // An employee has at most one approved leave on a day
    String SHEET = """
            SELECT
                u.id,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.department,
                u.designation,
                u.staff_type AS staffType,
                sa.status AS mark,
                t.type_name AS leaveType,
                lr.half_day AS halfDayLeave
            FROM users u
            LEFT JOIN staff_attendance sa
                ON sa.user_id = u.id
                AND sa.attendance_date = :toDate
            LEFT JOIN leave_requests lr
                ON lr.user_id = u.id
                AND lr.status = 'APPROVED'
                AND lr.start_date <= :toDate
                AND lr.end_date >= :fromDate
            LEFT JOIN leave_types t
                ON t.id = lr.leave_type_id
            """;


    // Both dates are the day of the sheet

    @Query(value = SHEET + WORKING + """
            ORDER BY u.first_name, u.last_name, u.id
            """, nativeQuery = true)
    List<AttendanceSheetProjection> findSheet(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);


    @Query(value = SHEET + WORKING + """
                AND u.id IN (:userIds)
            """, nativeQuery = true)
    List<AttendanceSheetProjection> findSheetOf(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("userIds") Collection<Long> userIds);


    @Query(value = EMPLOYEE + WORKING + """
            ORDER BY u.first_name, u.last_name, u.id
            """,
            countQuery = "SELECT COUNT(*) FROM users u\n" + WORKING,
            nativeQuery = true)
    Page<EmployeeProjection> findEmployees(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);


    @Query(value = EMPLOYEE + """
            WHERE u.id = :userId
            """, nativeQuery = true)
    Optional<EmployeeProjection> findEmployee(@Param("userId") Long userId);


    @Query(value = """
            SELECT
                user_id AS userId,
                attendance_date AS attendanceDate,
                status
            FROM staff_attendance
            WHERE user_id IN (:userIds)
                AND attendance_date BETWEEN :fromDate AND :toDate
            """, nativeQuery = true)
    List<AttendanceMarkProjection> findMarks(
            @Param("userIds") Collection<Long> userIds,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);


    // Saves everybody in one query. A day that was already marked is corrected.

    @Modifying
    @Query(value = """
            INSERT INTO staff_attendance (
                school_id,
                user_id,
                attendance_date,
                status,
                created_by,
                created_at,
                modified_by,
                updated_at
            )
            SELECT
                marks.school_id,
                marks.user_id,
                marks.attendance_date,
                marks.new_status,
                marks.marked_by,
                marks.marked_at,
                marks.marked_by,
                marks.marked_at
            FROM (
                SELECT
                    u.school_id,
                    u.id AS user_id,
                    CAST(:date AS DATE) AS attendance_date,
                    CASE
                        WHEN u.id IN (:absentIds) THEN 'ABSENT'
                        WHEN u.id IN (:halfDayIds) THEN 'HALF_DAY'
                        ELSE 'PRESENT'
                    END AS new_status,
                    :userId AS marked_by,
                    CURRENT_TIMESTAMP(6) AS marked_at
                FROM users u
                WHERE u.id IN (:userIds)
                    AND u.school_id = :schoolId
            ) marks
            ON DUPLICATE KEY UPDATE
                status = marks.new_status,
                modified_by = marks.marked_by,
                updated_at = marks.marked_at
            """, nativeQuery = true)
    int saveMarks(
            @Param("schoolId") Long schoolId,
            @Param("date") LocalDate date,
            @Param("userIds") Collection<Long> userIds,
            @Param("absentIds") Collection<Long> absentIds,
            @Param("halfDayIds") Collection<Long> halfDayIds,
            @Param("userId") Long userId);
}
