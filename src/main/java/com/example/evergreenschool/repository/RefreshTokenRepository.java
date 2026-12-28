package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @Modifying(clearAutomatically = true)
    @Query(value = """
            INSERT INTO refresh_tokens (
                user_id,
                refresh_token_hash,
                status,
                ip_address,
                expires_at,
                created_at,
                updated_at
            )
            VALUES (
                :userId,
                :tokenHash,
                'ACTIVE',
                :ipAddress,
                :expiresAt,
                CURRENT_TIMESTAMP(6),
                CURRENT_TIMESTAMP(6)
            )
            ON DUPLICATE KEY UPDATE
                refresh_token_hash = :tokenHash,
                status = 'ACTIVE',
                ip_address = :ipAddress,
                expires_at = :expiresAt,
                revoked_at = NULL,
                previous_token_hash = NULL,
                rotated_at = NULL,
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int createOrUpdateToken(
            @Param("userId") Long userId,
            @Param("tokenHash") String tokenHash,
            @Param("ipAddress") String ipAddress,
            @Param("expiresAt") LocalDateTime expiresAt);


    // MySQL sets the columns from left to right, so the old hash is kept first

    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET previous_token_hash = refresh_token_hash,
                refresh_token_hash = :newTokenHash,
                rotated_at = CURRENT_TIMESTAMP(6),
                ip_address = :ipAddress,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE refresh_token_hash = :oldTokenHash
            AND status = 'ACTIVE'
            AND expires_at > CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int rotateToken(
            @Param("oldTokenHash") String oldTokenHash,
            @Param("newTokenHash") String newTokenHash,
            @Param("ipAddress") String ipAddress);


    // A token that was already exchanged for a new one came again, so somebody has a
    // copy of it. The first seconds do not count: two tabs of one browser can send
    // the same token at the same moment.

    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET status = 'REVOKED',
                session_version = session_version + 1,
                revoked_at = CURRENT_TIMESTAMP(6),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE previous_token_hash = :tokenHash
            AND status = 'ACTIVE'
            AND rotated_at < CURRENT_TIMESTAMP(6) - INTERVAL 30 SECOND
            """, nativeQuery = true)
    int revokeReusedToken(@Param("tokenHash") String tokenHash);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET status = 'REVOKED',
                session_version = session_version + 1,
                revoked_at = CURRENT_TIMESTAMP(6),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE user_id = :userId
            AND status = 'ACTIVE'
            """, nativeQuery = true)
    int revokeByUserId(@Param("userId") Long userId);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET status = 'REVOKED',
                session_version = session_version + 1,
                revoked_at = CURRENT_TIMESTAMP(6),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE refresh_token_hash = :tokenHash
            AND status = 'ACTIVE'
            """, nativeQuery = true)
    int revokeByTokenHash(@Param("tokenHash") String tokenHash);
}
