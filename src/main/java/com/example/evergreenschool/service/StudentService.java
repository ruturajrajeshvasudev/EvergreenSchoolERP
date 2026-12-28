package com.example.evergreenschool.service;

import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.StudentDetailsResponse;
import com.example.evergreenschool.dto.StudentRegistrationRequest;
import com.example.evergreenschool.dto.StudentRegistrationResponse;
import com.example.evergreenschool.dto.StudentSummaryResponse;
import com.example.evergreenschool.dto.StudentUpdateRequest;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Students of a school. The caller must have checked that the user may use this school.
 */
public interface StudentService {

    StudentRegistrationResponse registerStudent(
            Long schoolId, StudentRegistrationRequest request, AuthenticatedUser actor);

    StudentDetailsResponse getStudent(Long schoolId, Long studentId);

    // No yearId means all students, with their class in the current year

    Page<StudentSummaryResponse> getStudents(
            Long schoolId, Long yearId, Long classId,
            StudentStatus status, String search, Pageable pageable);

    void updateStudent(
            Long schoolId, Long studentId, StudentUpdateRequest request, AuthenticatedUser actor);

    void updateStatus(
            Long schoolId, Long studentId, StudentStatus status, AuthenticatedUser actor);
}
