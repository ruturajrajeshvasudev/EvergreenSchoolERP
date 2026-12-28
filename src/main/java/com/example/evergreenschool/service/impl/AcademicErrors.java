package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.repository.AcademicYearRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Error messages shared by the academic services. The extra queries here run
 * only after a request was already refused.
 */
@Component
@RequiredArgsConstructor
class AcademicErrors {

    private final AcademicYearRepository academicYearRepository;


    // A list found no year

    ResponseStatusException yearNotFound(Long yearId) {

        return notFound(yearId == null
                ? "No current academic year is set for this school."
                : "The academic year was not found.");
    }


    // Nothing could be added to the year. If the year is open, it was for the other reason.

    ResponseStatusException yearRefused(Long schoolId, Long yearId, String otherReason) {

        return academicYearRepository.findStatus(yearId, schoolId)
                .map(status -> isArchived(AcademicYearStatus.valueOf(status))
                        ? archived()
                        : conflict(otherReason))
                .orElseGet(() -> notFound("The academic year was not found."));
    }


    ResponseStatusException schoolNotFound() {
        return notFound("The school was not found.");
    }

    ResponseStatusException teacherNotFound() {
        return notFound("The teacher is not an active teaching staff member of this school.");
    }

    ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    ResponseStatusException archived() {
        return conflict("This academic year is archived and cannot be changed.");
    }

    static boolean isArchived(AcademicYearStatus status) {
        return status == AcademicYearStatus.ARCHIVED;
    }


    // Any other database error is left to GlobalExceptionHandler

    RuntimeException duplicate(DataIntegrityViolationException exception, String message) {
        return DatabaseErrors.isDuplicateEntry(exception) ? conflict(message) : exception;
    }


    // " Class   5 " and "Class 5" are the same name

    static String clean(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    static String cleanToNull(String text) {
        return text == null || text.isBlank() ? null : clean(text);
    }
}
