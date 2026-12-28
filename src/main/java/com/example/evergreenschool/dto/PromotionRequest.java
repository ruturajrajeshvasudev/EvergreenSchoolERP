package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Everybody who is not in the exceptions goes to nextClassId, or has passed out if this is the
 * last class. A student who failed is never included in that.
 */
public record PromotionRequest(

        @Positive(message = "Invalid class ID.")
        Long nextClassId,

        // Left out: false
        Boolean lastClass,

        @Size(max = 1000, message = "At most 1000 students can be sent at once.")
        List<@NotNull(message = "Please enter the student.") @Valid PromotionDecisionRequest> exceptions

) {

    public PromotionRequest {
        lastClass = Boolean.TRUE.equals(lastClass);
    }
}
