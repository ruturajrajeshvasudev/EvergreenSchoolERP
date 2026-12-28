package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.PromotionDecision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PromotionDecisionRequest(

        @NotNull(message = "Invalid student ID.")
        @Positive(message = "Invalid student ID.")
        Long studentId,

        // Null: the management decides
        PromotionDecision decision,

        // Only for PROMOTE and REPEAT. Without it: the new class of everybody, or for
        // REPEAT the same class and section in the next year.
        @Positive(message = "Invalid class ID.")
        Long nextClassId

) {
}
