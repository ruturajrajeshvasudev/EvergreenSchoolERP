package com.example.evergreenschool.dto;

public record TeacherResponse(

        Long id,
        String employeeCode,
        String firstName,
        String lastName,

        // False when the teacher was blocked or deleted: select another one
        boolean active
) {
}
