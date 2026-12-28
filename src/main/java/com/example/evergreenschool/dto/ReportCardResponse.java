package com.example.evergreenschool.dto;

/**
 * Everything on the report card of one student. The UI makes the PDF.
 */
public record ReportCardResponse(ReportHeaderResponse header, StudentResultResponse student) {
}
