package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * nextClassId and lastClass are only for a class without a request, and mean the same as in
 * PromotionRequest.
 */
public record ApprovePromotionRequest(

        // As it was shown. If the class teacher has changed the request since, nothing is saved.
        LocalDateTime requestedAt,

        @Positive(message = "Invalid class ID.")
        Long nextClassId,

        // Left out: false
        Boolean lastClass,

        // Only the students whose decision is new or different
        @Size(max = 1000, message = "At most 1000 students can be sent at once.")
        List<@NotNull(message = "Please enter the student.") @Valid PromotionDecisionRequest> decisions

) {

    public ApprovePromotionRequest {
        lastClass = Boolean.TRUE.equals(lastClass);
    }
}
