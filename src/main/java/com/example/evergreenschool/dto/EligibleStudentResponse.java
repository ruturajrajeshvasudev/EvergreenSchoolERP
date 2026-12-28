package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.FeeAssignmentStatus;

public record EligibleStudentResponse(

        Long studentId,
        String admissionNumber,
        String firstName,
        String middleName,
        String lastName,
        String sectionName,
        String rollNumber,
        FeeAssignmentStatus assignmentStatus

) {
}
