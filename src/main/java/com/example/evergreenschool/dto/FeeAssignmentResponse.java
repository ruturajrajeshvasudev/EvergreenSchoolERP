package com.example.evergreenschool.dto;

public record FeeAssignmentResponse(

        // Different students in the request
        int totalSelected,
        int successfullyAssigned,
        int alreadyAssigned,
        String message

) {
}
