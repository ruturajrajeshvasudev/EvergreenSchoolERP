package com.example.evergreenschool.service;

import com.example.evergreenschool.domain.LeaveStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.Set;

/**
 * The flag hr is true for the IT admin and for everybody with the HRMS module.
 */
public interface LeaveService {

    MyLeaveBalanceResponse getMyBalance(AuthenticatedUser actor);

    Page<LeaveRequestResponse> getMyLeaves(AuthenticatedUser actor, Pageable pageable);

    AppliedLeaveResponse applyForMyself(ApplyLeaveRequest request, AuthenticatedUser actor);

    AppliedLeaveResponse applyForEmployee(
            Long schoolId, ApplyLeaveRequest request, AuthenticatedUser actor);

    Page<LeaveRequestResponse> getApprovals(
            AuthenticatedUser actor, boolean hr, Pageable pageable);

    LeaveStatusResponse decide(
            Long leaveId, LeaveDecisionRequest request, AuthenticatedUser actor, boolean hr);

    LeaveStatusResponse cancel(Long leaveId, AuthenticatedUser actor, boolean hr);

    Page<LeaveRequestResponse> getLeaves(
            Long schoolId, Set<LeaveStatus> statuses, Long userId,
            LocalDate from, LocalDate to, Pageable pageable);

    Page<EmployeeLeaveBalanceResponse> getBalances(Long schoolId, Pageable pageable);
}
