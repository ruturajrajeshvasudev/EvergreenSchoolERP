package com.example.evergreenschool.dto;

import java.util.List;

/**
 * The report cards of a whole class in one answer. The UI makes the PDF.
 */
public record ClassResultsResponse(

        ReportHeaderResponse header,
        int totalStudents,
        int passed,
        int failed,
        List<StudentResultResponse> students

) {
}
