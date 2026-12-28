package com.example.evergreenschool.dto;

/**
 * How many students have which decision. withoutDecision: the Super Admin must decide.
 * alreadyInNewYear: somebody had placed them in a class of the new year before.
 */
public record PromotionResponse(

        String message,
        int promoted,
        int repeated,
        int left,
        int passedOut,
        int withoutDecision,
        int alreadyInNewYear

) {
}
