package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.projection.AuthenticatedUserProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query(value = """
            SELECT * FROM users
            WHERE id = :id
            AND status != 'DELETED'
            """, nativeQuery = true)
    Optional<User> findActiveRecordById(@Param("id") Long id);


    @Query(value = """
            SELECT * FROM users
            WHERE username = :username
            AND status != 'DELETED'
            """, nativeQuery = true)
    Optional<User> findByUsername(
            @Param("username") String username);


    @Query(value = """
            SELECT EXISTS(
                SELECT 1 FROM users
                WHERE username = :username
            )
            """, nativeQuery = true)
    long existsByUsername(@Param("username") String username);


    @Query(value = """
            SELECT * FROM users
            WHERE status != 'DELETED'
            ORDER BY id DESC
            """,
            countQuery = """
                    SELECT COUNT(*) FROM users
                    WHERE status != 'DELETED'
                    """, nativeQuery = true)
    Page<User> findAllUsers(Pageable pageable);


    @Query(value = """
            SELECT * FROM users
            WHERE school_id = :schoolId
            AND status != 'DELETED'
            ORDER BY id DESC
            """,
            countQuery = """
                    SELECT COUNT(*) FROM users
                    WHERE school_id = :schoolId
                    AND status != 'DELETED'
                    """, nativeQuery = true)
    Page<User> findUsersBySchoolId(
            @Param("schoolId") String schoolId,
            Pageable pageable);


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
            @Param("schoolId") String schoolId,
            @Param("firstName") String firstName,
            @Param("lastName") String lastName,
            @Param("username") String username,
            @Param("email") String email,
            @Param("mobile") String mobile,
            @Param("passwordHash") String passwordHash,
            @Param("createdBy") Long createdBy);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE users
            SET first_name = :firstName,
                last_name = :lastName,
                email = :email,
                mobile = :mobile,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status != 'DELETED'
            """, nativeQuery = true)
    int updateUser(
            @Param("id") Long id,
            @Param("firstName") String firstName,
            @Param("lastName") String lastName,
            @Param("email") String email,
            @Param("mobile") String mobile,
            @Param("modifiedBy") Long modifiedBy);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE users
            SET password_hash = :passwordHash,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status != 'DELETED'
            """, nativeQuery = true)
    int updatePassword(
            @Param("id") Long id,
            @Param("passwordHash") String passwordHash,
            @Param("modifiedBy") Long modifiedBy);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE users
            SET status = :status,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status != 'DELETED'
            """, nativeQuery = true)
    int updateStatus(
            @Param("id") Long id,
            @Param("status") String status,
            @Param("modifiedBy") Long modifiedBy);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE users
            SET status = 'DELETED',
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status != 'DELETED'
            """, nativeQuery = true)
    int softDeleteById(
            @Param("id") Long id,
            @Param("modifiedBy") Long modifiedBy);

    @Query(value = """
            SELECT * FROM users
            WHERE username = :username
            """, nativeQuery = true)
    Optional<User> findByUsernameIncludingDeleted(
            @Param("username") String username);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE users
            SET first_name = :firstName,
                last_name = :lastName,
                email = :email,
                mobile = :mobile,
                password_hash = :passwordHash,
                status = 'ACTIVE',
                last_login = NULL,
                modified_by = :modifiedBy,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id
            AND status = 'DELETED'
            """, nativeQuery = true)
    int reactivateUser(
            @Param("id") Long id,
            @Param("firstName") String firstName,
            @Param("lastName") String lastName,
            @Param("email") String email,
            @Param("mobile") String mobile,
            @Param("passwordHash") String passwordHash,
            @Param("modifiedBy") Long modifiedBy);


    @Modifying
    @Query(value = """
            UPDATE users
            SET last_login = :lastLogin
            WHERE id = :userId
            AND status = 'ACTIVE'
            """, nativeQuery = true)
    int updateLastLogin(
            @Param("userId") Long userId,
            @Param("lastLogin") LocalDateTime lastLogin);


    @Query(value = """
            SELECT COUNT(*) FROM users
            WHERE school_id IS NULL
            """, nativeQuery = true)
    long countGlobalUsers();


    @Query(value = """
            SELECT * FROM users
            WHERE id = :userId
            AND status = 'ACTIVE'
            FOR UPDATE
            """, nativeQuery = true)
    Optional<User> findActiveUserForUpdate(
            @Param("userId") Long userId);


    @Query(value = """
            SELECT
                id,
                school_id,
                first_name,
                last_name,
                username,
                email,
                mobile,
                password_hash,
                status,
                last_login,
                created_by,
                modified_by,
                created_at,
                updated_at
            FROM users
            WHERE username = :username
            AND status = 'ACTIVE'
            FOR UPDATE
            """, nativeQuery = true)
    Optional<User> findActiveUserByUsernameForUpdate(
            @Param("username") String username);

    @Query(value = """
            SELECT
                u.id AS userId,
                u.username AS username,
                u.school_id AS schoolId
            FROM users u
            INNER JOIN refresh_tokens rt
                ON rt.user_id = u.id
            WHERE u.id = :userId
            AND u.status = 'ACTIVE'
            AND rt.status = 'ACTIVE'
            AND rt.expires_at > CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    Optional<AuthenticatedUserProjection> findAuthenticatedUser(
            @Param("userId") Long userId);
}