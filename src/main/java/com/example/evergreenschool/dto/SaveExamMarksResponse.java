package com.example.evergreenschool.dto;

public record SaveExamMarksResponse(

        String message,
        int students,

        // Students with complete marks, after this save
        int entered
) {
}
