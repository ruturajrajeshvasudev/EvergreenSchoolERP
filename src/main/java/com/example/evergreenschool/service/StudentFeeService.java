package com.example.evergreenschool.service;

import com.example.evergreenschool.domain.StudentStatus;
import com.example.evergreenschool.dto.EligibleStudentResponse;
import com.example.evergreenschool.dto.FeeAssignmentRequest;
import com.example.evergreenschool.dto.FeeAssignmentResponse;
import com.example.evergreenschool.dto.StudentDuesResponse;
import com.example.evergreenschool.dto.StudentFeeAccountResponse;
import com.example.evergreenschool.dto.UpdateStudentFeeRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface StudentFeeService {

    List<EligibleStudentResponse> getEligibleStudents(
            Long schoolId, Long structureId);

    FeeAssignmentResponse assignFees(Long schoolId, Long userId, FeeAssignmentRequest request);

    // No yearId means the current year

    Page<StudentDuesResponse> getStudentDues(
            Long schoolId, Long yearId, Long classId,
            StudentStatus status, String search, boolean onlyDue, Pageable pageable);

    StudentFeeAccountResponse getStudentAccount(Long schoolId, Long studentId);

    void updateStudentFee(
            Long schoolId, Long userId, Long studentFeeId, UpdateStudentFeeRequest request);
}
