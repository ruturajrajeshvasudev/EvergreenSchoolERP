package com.example.evergreenschool.entity;

import com.example.evergreenschool.domain.RefreshTokenStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "refresh_tokens",
        indexes = @Index(name = "idx_refresh_tokens_previous", columnList = "previous_token_hash"))
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id",
            nullable = false, unique = true)
    private Long userId;

    @Column(name = "refresh_token_hash",
            nullable = false, unique = true, length = 64)
    private String refreshTokenHash;

    // The token before the last refresh, to notice when a stolen one is used
    @Column(name = "previous_token_hash", length = 64)
    private String previousTokenHash;

    @Column(name = "rotated_at")
    private LocalDateTime rotatedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RefreshTokenStatus status;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    // Goes up at every logout, block or password change. Access tokens carry the
    // version they were made for, so older ones stop working for good.
    @Column(name = "session_version", nullable = false,
            columnDefinition = "bigint not null default 0")
    private long sessionVersion;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}