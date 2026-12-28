package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.CommonExceptionCapture;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

public interface CommonExceptionCaptureRepository
        extends Repository<CommonExceptionCapture, Long> {

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO common_exception_capture (
                user_id,
                api,
                exception_name,
                stack_trace,
                occurred_at
            )
            VALUES (
                :userId,
                :api,
                :exceptionName,
                :stackTrace,
                :occurredAt
            )
            """, nativeQuery = true)
    void insert(
            @Param("userId") Long userId,
            @Param("api") String api,
            @Param("exceptionName") String exceptionName,
            @Param("stackTrace") String stackTrace,
            @Param("occurredAt") LocalDateTime occurredAt
    );
}
