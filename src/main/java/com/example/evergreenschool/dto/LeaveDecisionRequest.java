package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.LeaveDecision;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LeaveDecisionRequest(

        @NotNull(message = "Please approve or reject the leave.")
        LeaveDecision decision,

        @Size(max = 500, message = "Note cannot exceed 500 characters.")
        String note

) {

    @AssertTrue(message = "Please enter a note to reject the leave.")
    public boolean isNoteGiven() {
        return decision != LeaveDecision.REJECTED || (note != null && !note.isBlank());
    }
}
