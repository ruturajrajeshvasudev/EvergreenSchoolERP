package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.RefreshToken;
import com.example.evergreenschool.repository.projection.RefreshTokenProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @Query(value = """
            SELECT * FROM refresh_tokens
            WHERE user_id = :userId
            """, nativeQuery = true)
    Optional<RefreshToken> findByUserId(@Param("userId") Long userId);


    @Query(value = """
            SELECT * FROM refresh_tokens
            WHERE refresh_token_hash = :tokenHash
            AND status = 'ACTIVE'
            AND expires_at > CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    Optional<RefreshTokenProjection> findValidToken(@Param("tokenHash") String tokenHash);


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
                updated_at = CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int createOrUpdateToken(@Param("userId") Long userId, @Param("tokenHash") String tokenHash, @Param("ipAddress") String ipAddress, @Param("expiresAt") LocalDateTime expiresAt);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET refresh_token_hash = :newTokenHash,
                ip_address = :ipAddress,
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE user_id = :userId
            AND refresh_token_hash = :oldTokenHash
            AND status = 'ACTIVE'
            AND expires_at > CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int rotateToken(@Param("userId") Long userId, @Param("oldTokenHash") String oldTokenHash, @Param("newTokenHash") String newTokenHash, @Param("ipAddress") String ipAddress);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET status = 'REVOKED',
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
                revoked_at = CURRENT_TIMESTAMP(6),
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE refresh_token_hash = :tokenHash
            AND status = 'ACTIVE'
            """, nativeQuery = true)
    int revokeByTokenHash(@Param("tokenHash") String tokenHash);


    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_tokens
            SET status = 'EXPIRED',
                updated_at = CURRENT_TIMESTAMP(6)
            WHERE status = 'ACTIVE'
            AND expires_at <= CURRENT_TIMESTAMP(6)
            """, nativeQuery = true)
    int markExpiredTokens();

}