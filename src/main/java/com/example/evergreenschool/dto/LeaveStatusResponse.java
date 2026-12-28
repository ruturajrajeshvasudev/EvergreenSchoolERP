package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveStatus;

public record LeaveStatusResponse(

        Long id,
        LeaveStatus status,
        String message

) {
}
