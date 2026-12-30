package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.projection.AuthenticatedUserProjection;
import com.example.evergreenschool.repository.projection.ManagerCheckProjection;
import com.example.evergreenschool.repository.projection.UserAccountProjection;
import com.example.evergreenschool.repository.projection.UserDetailsProjection;
import com.example.evergreenschool.repository.projection.UserProfileProjection;
import com.example.evergreenschool.repository.projection.UserSummaryProjection;
import com.example.evergreenschool.repository.projection.UsernameOwnerProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    String ACCOUNT = """
            SELECT
                u.id,
                u.school_id AS schoolId,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.username,
                u.email,
                u.mobile,
                u.password_hash AS passwordHash,
                u.status,
                u.last_login AS lastLogin,
                u.created_by AS createdBy,
                u.modified_by AS modifiedBy,
                u.created_at AS createdAt,
                u.updated_at AS updatedAt,
                COALESCE(rt.session_version, 0) AS sessionVersion,
                rt.expires_at AS sessionExpiresAt
            FROM users u
            LEFT JOIN refresh_tokens rt
                ON rt.user_id = u.id
            """;

    String ACTIVE_USER_OF_ACTIVE_SCHOOL = """
            AND u.status = 'ACTIVE'
            AND (
                u.school_id IS NULL
                OR EXISTS(
                    SELECT 1 FROM schools s
                    WHERE s.id = u.school_id
                    AND s.status = 'ACTIVE'
                    AND s.deleted_at IS NULL
                    AND CURRENT_DATE BETWEEN s.activation_start_date
                        AND s.activation_end_date
                )
            )
            """;

    // The roles of a user as one JSON list, so that reading users needs no
    // second query for their roles

    String ROLES = """
            CAST((
                SELECT JSON_ARRAYAGG(JSON_OBJECT(
                    'id', r.id, 'roleName', r.role_name, 'status', r.status))
                FROM user_role_mapping urm
                INNER JOIN school_roles r
                    ON r.id = urm.role_id
                WHERE urm.user_id = u.id
                    AND urm.status = 'ACTIVE'
            ) AS CHAR) AS roles
            """;

    // A null schoolId means any school, and only the IT admin may pass that.
    // Users without a school (the IT admin) are never found here.
    String SCHOOL_USER = """
            SELECT
                u.id, u.school_id, u.first_name, u.last_name, u.username,
                u.email, u.mobile, u.password_hash, u.must_change_password,
                u.gender, u.date_of_birth,
                u.address, u.employee_code, u.department, u.designation,
                u.staff_type, u.employment_type,
                u.joining_date, u.relieving_date, u.reporting_manager_id,
                u.employment_status, u.emergency_contact_name,
                u.emergency_contact_number, u.status, u.last_login,
                u.created_by, u.modified_by, u.created_at, u.updated_at
            FROM users u
            WHERE u.id = :id
            AND u.school_id IS NOT NULL
            AND (:schoolId IS NULL OR u.school_id = :schoolId)
            """;


    // LOGIN AND ACCESS CHECK

    @Query(value = ACCOUNT + """
            WHERE u.id = :id
            AND u.status = 'ACTIVE'
            """, nativeQuery = true)
    Optional<UserAccountProjection> findActiveAccountById(@Param("id") Long id);


    @Query(value = ACCOUNT + """
            WHERE u.username = :username
            AND u.status != 'DELETED'
            """, nativeQuery = true)
    Optional<UserAccountProjection> findAccountByUsername(
            @Param("username") String username);


    @Query(value = ACCOUNT + """
            WHERE u.username = :username
            """ + ACTIVE_USER_OF_ACTIVE_SCHOOL, nativeQuery = true)
    Optional<UserAccountProjection> findLoginAccount(
            @Param("username") String username);


    @Query(value = ACCOUNT + """
            WHERE rt.refresh_token_hash = :tokenHash
            """ + ACTIVE_USER_OF_ACTIVE_SCHOOL, nativeQuery = true)
    Optional<UserAccountProjection> findSessionAccount(
            @Param("tokenHash") String tokenHash);


    @Query(value = """
            SELECT password_hash FROM users
            WHERE username = :username
            """, nativeQuery = true)
    Optional<String> findPasswordHashByUsername(
            @Param("username") String username);


    @Query(value = """
            SELECT EXISTS(
                SELECT 1 FROM users
                WHERE username = :username
            )
            """, nativeQuery = true)
    long existsByUsername(@Param("username") String username);


    @Query(value = """
            SELECT COUNT(*) FROM users
            WHERE school_id IS NULL
            """, nativeQuery = true)
    long countGlobalUsers();


    // The password hash is checked again, so a login that started before a
    // password change cannot open a session after it

    @Modifying
    @Query(value = """
            UPDATE users
            SET last_login = :lastLogin
            WHERE id = :userId
            AND status = 'ACTIVE'
            AND password_hash = :passwordHash
            """, nativeQuery = true)
    int updateLastLogin(
            @Param("userId") Long userId,
            @Param("passwordHash") String passwordHash,
            @Param("lastLogin") LocalDateTime lastLogin);


    // One row for every module of every active role of the user. hrmsEnabled,
    // timetableEnabled and examinationEnabled are about the school, not the roles: every
    // employee may then use their own HRMS, see the timetables and enter the marks of the
    // classes they teach.
    // superAdmin is 1 on the rows of the fixed role (FixedRole.SUPER_ADMIN).

    @Query(value = """
            SELECT DISTINCT
                u.id AS userId,
                u.username AS username,
                u.school_id AS schoolId,
                m.module_key AS moduleKey,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping hsm
                    INNER JOIN modules hm
                        ON hm.id = hsm.module_id
                    WHERE hsm.school_id = u.school_id
                        AND hsm.status = 'ACTIVE'
                        AND hm.module_key = 'HRMS'
                        AND hm.status = 'ACTIVE'
                ) AS hrmsEnabled,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping tsm
                    INNER JOIN modules tm
                        ON tm.id = tsm.module_id
                    WHERE tsm.school_id = u.school_id
                        AND tsm.status = 'ACTIVE'
                        AND tm.module_key = 'TIMETABLE_MGMT'
                        AND tm.status = 'ACTIVE'
                ) AS timetableEnabled,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping xsm
                    INNER JOIN modules xm
                        ON xm.id = xsm.module_id
                    WHERE xsm.school_id = u.school_id
                        AND xsm.status = 'ACTIVE'
                        AND xm.module_key = 'EXAMINATION'
                        AND xm.status = 'ACTIVE'
                ) AS examinationEnabled,
                COALESCE(r.role_name = 'Super Admin', 0) AS superAdmin,
                u.must_change_password + 0 AS mustChangePassword
            FROM users u
            INNER JOIN refresh_tokens rt
                ON rt.user_id = u.id
            LEFT JOIN schools s
                ON s.id = u.school_id
                AND s.status = 'ACTIVE'
                AND s.deleted_at IS NULL
                AND CURRENT_DATE BETWEEN s.activation_start_date
                    AND s.activation_end_date
            LEFT JOIN user_role_mapping urm
                ON urm.user_id = u.id
                AND urm.status = 'ACTIVE'
            LEFT JOIN school_roles r
                ON r.id = urm.role_id
                AND r.school_id = u.school_id
                AND r.status = 'ACTIVE'
            LEFT JOIN role_module_mapping rmm
                ON rmm.role_id = r.id
                AND rmm.status = 'ACTIVE'
            LEFT JOIN school_module_mapping sm
                ON sm.id = rmm.school_module_mapping_id
                AND sm.school_id = u.school_id
                AND sm.status = 'ACTIVE'
            LEFT JOIN modules m
                ON m.id = sm.module_id
                AND m.status = 'ACTIVE'
            WHERE u.id = :userId
            AND u.status = 'ACTIVE'
            AND rt.status = 'ACTIVE'
            AND rt.session_version = :sessionVersion
            AND rt.expires_at > CURRENT_TIMESTAMP(6)
            AND (u.school_id IS NULL OR s.id IS NOT NULL)
            """, nativeQuery = true)
    List<AuthenticatedUserProjection> findAuthenticatedUser(
            @Param("userId") Long userId,
            @Param("sessionVersion") long sessionVersion);


    // The same roles and modules as the access check above, with their names. The
    // supervisor is joined by primary key, and the classes of a class teacher come along
    // as one JSON list, so the profile stays one query.

    @Query(value = """
            SELECT
                u.id,
                u.username,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.email,
                u.mobile,
                u.school_id AS schoolId,
                s.school_name AS schoolName,
                u.must_change_password + 0 AS mustChangePassword,
                EXISTS(
                    SELECT 1
                    FROM users team
                    WHERE team.reporting_manager_id = u.id
                        AND team.status <> 'DELETED'
                ) AS manager,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping hsm
                    INNER JOIN modules hm
                        ON hm.id = hsm.module_id
                    WHERE hsm.school_id = u.school_id
                        AND hsm.status = 'ACTIVE'
                        AND hm.module_key = 'HRMS'
                        AND hm.status = 'ACTIVE'
                ) AS hrmsEnabled,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping asm
                    INNER JOIN modules am
                        ON am.id = asm.module_id
                    WHERE asm.school_id = u.school_id
                        AND asm.status = 'ACTIVE'
                        AND am.module_key = 'ATTENDANCE'
                        AND am.status = 'ACTIVE'
                ) AS attendanceEnabled,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping tsm
                    INNER JOIN modules tm
                        ON tm.id = tsm.module_id
                    WHERE tsm.school_id = u.school_id
                        AND tsm.status = 'ACTIVE'
                        AND tm.module_key = 'TIMETABLE_MGMT'
                        AND tm.status = 'ACTIVE'
                ) AS timetableEnabled,
                EXISTS(
                    SELECT 1
                    FROM school_module_mapping xsm
                    INNER JOIN modules xm
                        ON xm.id = xsm.module_id
                    WHERE xsm.school_id = u.school_id
                        AND xsm.status = 'ACTIVE'
                        AND xm.module_key = 'EXAMINATION'
                        AND xm.status = 'ACTIVE'
                ) AS examinationEnabled,
                CAST((
                    SELECT JSON_ARRAYAGG(JSON_OBJECT(
                        'classId', c.id,
                        'className', c.class_name,
                        'sectionName', c.section_name,
                        'academicYearId', y.id,
                        'yearName', y.year_name))
                    FROM school_classes c
                    INNER JOIN academic_years y
                        ON y.id = c.academic_year_id
                        AND y.status = 'CURRENT'
                    WHERE c.class_teacher_id = u.id
                        AND c.school_id = u.school_id
                        AND c.status = 'ACTIVE'
                ) AS CHAR) AS classTeacherOf,
                sup.id AS supervisorId,
                sup.employee_code AS supervisorEmployeeCode,
                sup.first_name AS supervisorFirstName,
                sup.last_name AS supervisorLastName,
                sup.department AS supervisorDepartment,
                sup.designation AS supervisorDesignation,
                r.id AS roleId,
                r.role_name AS roleName,
                m.module_key AS moduleKey,
                m.module_name AS moduleName
            FROM users u
            LEFT JOIN schools s
                ON s.id = u.school_id
            LEFT JOIN users sup
                ON sup.id = u.reporting_manager_id
                AND sup.school_id = u.school_id
                AND sup.status <> 'DELETED'
            LEFT JOIN user_role_mapping urm
                ON urm.user_id = u.id
                AND urm.status = 'ACTIVE'
            LEFT JOIN school_roles r
                ON r.id = urm.role_id
                AND r.school_id = u.school_id
                AND r.status = 'ACTIVE'
            LEFT JOIN role_module_mapping rmm
                ON rmm.role_id = r.id
                AND rmm.status = 'ACTIVE'
            LEFT JOIN school_module_mapping sm
                ON sm.id = rmm.school_module_mapping_id
                AND sm.school_id = u.school_id
                AND sm.status = 'ACTIVE'
            LEFT JOIN modules m
                ON m.id = sm.module_id
                AND m.status = 'ACTIVE'
            WHERE u.id = :userId
            AND u.status = 'ACTIVE'
            ORDER BY r.role_name, m.module_name
            """, nativeQuery = true)
    List<UserProfileProjection> findProfile(@Param("userId") Long userId);


    // Creates a user without a school (the IT admin)

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO users (
                school_id, first_name, last_name,
                username, email, mobile, password_hash,
                status, created_by, modified_by,
                created_at, updated_at
            )
            VALUES (
                :schoolId, :firstName, :lastName,
                :username, :email, :mobile, :passwordHash,
                'ACTIVE', :createdBy, :createdBy,
                CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
            )
            """, nativeQuery = true)
    int createUser(
            @Param("schoolId") Long schoolId,
            @Param("firstName") String firstName,
            @Param("lastName") String lastName,
            @Param("username") String username,
            @Param("email") String email,
            @Param("mobile") String mobile,
            @Param("passwordHash") String passwordHash,
            @Param("createdBy") Long createdBy);


    // USER MANAGEMENT

    @Query(value = SCHOOL_USER + """
            AND u.status != 'DELETED'
            """, nativeQuery = true)
    Optional<User> findSchoolUser(
            @Param("id") Long id,
            @Param("schoolId") Long schoolId);


    @Query(value = SCHOOL_USER + """
            AND u.status != 'DELETED'
            FOR UPDATE
            """, nativeQuery = true)
    Optional<User> findSchoolUserForUpdate(
            @Param("id") Long id,
            @Param("schoolId") Long schoolId);


    @Query(value = SCHOOL_USER + """
            AND u.status = 'DELETED'
            FOR UPDATE
            """, nativeQuery = true)
    Optional<User> findDeletedSchoolUserForUpdate(
            @Param("id") Long id,
            @Param("schoolId") Long schoolId);


    // A null schoolId means any school, and only the IT admin may pass that

    @Query(value = """
            SELECT
                u.id,
                u.school_id AS schoolId,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.username,
                u.email,
                u.mobile,
                u.gender,
                u.date_of_birth AS dateOfBirth,
                u.address,
                u.employee_code AS employeeCode,
                u.department,
                u.designation,
                u.staff_type AS staffType,
                u.employment_type AS employmentType,
                u.joining_date AS joiningDate,
                u.relieving_date AS relievingDate,
                u.reporting_manager_id AS reportingManagerId,
                u.employment_status AS employmentStatus,
                u.emergency_contact_name AS emergencyContactName,
                u.emergency_contact_number AS emergencyContactNumber,
                u.status,
                u.last_login AS lastLogin,
                u.created_by AS createdBy,
                u.created_at AS createdAt,
                u.modified_by AS modifiedBy,
                u.updated_at AS updatedAt,
            """ + ROLES + """
            FROM users u
            WHERE u.id = :id
            AND u.school_id IS NOT NULL
            AND (:schoolId IS NULL OR u.school_id = :schoolId)
            AND u.status != 'DELETED'
            """, nativeQuery = true)
    Optional<UserDetailsProjection> findUserDetails(
            @Param("id") Long id,
            @Param("schoolId") Long schoolId);


    // Who has this username, in any school and with any status

    @Query(value = """
            SELECT
                id,
                school_id AS schoolId,
                status
            FROM users
            WHERE username = :username
            """, nativeQuery = true)
    Optional<UsernameOwnerProjection> findUsernameOwner(
            @Param("username") String username);


    @Query(value = """
            SELECT
                u.id,
                u.school_id AS schoolId,
                u.employee_code AS employeeCode,
                u.first_name AS firstName,
                u.last_name AS lastName,
                u.username,
                u.email,
                u.mobile,
                u.gender,
                u.department,
                u.designation,
                u.staff_type AS staffType,
                u.employment_type AS employmentType,
                u.employment_status AS employmentStatus,
                u.joining_date AS joiningDate,
                u.reporting_manager_id AS reportingManagerId,
                u.status,
                u.last_login AS lastLogin,
            """ + ROLES + """
            FROM users u
            WHERE u.school_id = :schoolId
            AND u.status IN ('ACTIVE', 'BLOCKED')
            ORDER BY u.id DESC
            """,
            countQuery = """
                    SELECT COUNT(*) FROM users
                    WHERE school_id = :schoolId
                    AND status IN ('ACTIVE', 'BLOCKED')
                    """, nativeQuery = true)
    Page<UserSummaryProjection> findUsersBySchoolId(
            @Param("schoolId") Long schoolId,
            Pageable pageable);


    // Walks up from the manager to the top, in one query

    @Query(value = """
            WITH RECURSIVE managers (id, manager_id) AS (
                SELECT id, reporting_manager_id
                FROM users
                WHERE id = :managerId
                AND school_id = :schoolId
                AND status = 'ACTIVE'
                UNION
                SELECT u.id, u.reporting_manager_id
                FROM users u
                INNER JOIN managers m
                    ON m.manager_id = u.id
            )
            SELECT
                COUNT(*) > 0 AS valid,
                COALESCE(MAX(id = :userId), 0) AS circular
            FROM managers
            """, nativeQuery = true)
    ManagerCheckProjection checkManager(
            @Param("managerId") Long managerId,
            @Param("schoolId") Long schoolId,
            @Param("userId") Long userId);


    // The supervisor of a new user when none was selected. If the school has several
    // Super Admins: the one who creates the user, otherwise the oldest one.

    @Query(value = """
            SELECT u.id
            FROM users u
            INNER JOIN user_role_mapping urm
                ON urm.user_id = u.id
                AND urm.status = 'ACTIVE'
            INNER JOIN school_roles r
                ON r.id = urm.role_id
                AND r.school_id = u.school_id
                AND r.role_name = 'Super Admin'
            WHERE u.school_id = :schoolId
            AND u.status = 'ACTIVE'
            ORDER BY u.id = :actorId DESC, u.id
            LIMIT 1
            """, nativeQuery = true)
    Optional<Long> findSuperAdminId(
            @Param("schoolId") Long schoolId,
            @Param("actorId") Long actorId);


    // A null schoolId is the IT admin. Only they can change a Super Admin.

    @Modifying
    @Query(value = """
            UPDATE users
            SET status = :newStatus,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND school_id IS NOT NULL
            AND (
                :schoolId IS NULL
                OR (
                    school_id = :schoolId
                    AND NOT EXISTS(
                        SELECT 1
                        FROM user_role_mapping urm
                        INNER JOIN school_roles r
                            ON r.id = urm.role_id
                        WHERE urm.user_id = users.id
                            AND urm.status = 'ACTIVE'
                            AND r.role_name = 'Super Admin'
                    )
                )
            )
            AND status IN (:currentStatuses)
            """, nativeQuery = true)
    int changeStatus(
            @Param("id") Long id,
            @Param("schoolId") Long schoolId,
            @Param("currentStatuses") Collection<String> currentStatuses,
            @Param("newStatus") String newStatus,
            @Param("modifiedBy") Long modifiedBy);


    @Query(value = """
            SELECT password_hash FROM users
            WHERE id = :id
            AND status = 'ACTIVE'
            """, nativeQuery = true)
    Optional<String> findActivePasswordHash(@Param("id") Long id);


    // Changes nothing if the password was changed by another request meanwhile

    @Modifying
    @Query(value = """
            UPDATE users
            SET password_hash = :newHash,
                must_change_password = 0,
                modified_by = :id,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status = 'ACTIVE'
            AND password_hash = :currentHash
            """, nativeQuery = true)
    int changePassword(
            @Param("id") Long id,
            @Param("currentHash") String currentHash,
            @Param("newHash") String newHash);


    @Modifying
    @Query(value = """
            UPDATE users
            SET password_hash = :newHash,
                must_change_password = 1,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND school_id IS NOT NULL
            AND status <> 'DELETED'
            """, nativeQuery = true)
    int resetPassword(
            @Param("id") Long id,
            @Param("newHash") String newHash,
            @Param("modifiedBy") Long modifiedBy);
}
