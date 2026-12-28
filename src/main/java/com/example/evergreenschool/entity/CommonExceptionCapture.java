package com.example.evergreenschool.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "common_exception_capture",
        indexes = {
                @Index(
                        name = "idx_common_exception_capture_occurred_at",
                        columnList = "occurred_at"
                )
        }
)
public class CommonExceptionCapture {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Null when nobody was logged in

    @Column(name = "user_id")
    private Long userId;

    // For example "POST /api/v1/users"

    @Column(nullable = false, length = 300)
    private String api;

    @Column(name = "exception_name", nullable = false, length = 255)
    private String exceptionName;

    @Column(name = "stack_trace", nullable = false, columnDefinition = "text not null")
    private String stackTrace;

    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;
}
