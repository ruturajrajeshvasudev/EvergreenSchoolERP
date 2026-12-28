package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.LeaveDecision;
import com.example.evergreenschool.domain.LeaveStatus;
import com.example.evergreenschool.domain.LeaveTypeStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.entity.LeaveRequest;
import com.example.evergreenschool.repository.HrmsSettingsRepository;
import com.example.evergreenschool.repository.LeaveRequestRepository;
import com.example.evergreenschool.repository.LeaveTypeRepository;
import com.example.evergreenschool.repository.StaffAttendanceRepository;
import com.example.evergreenschool.repository.projection.EmployeeProjection;
import com.example.evergreenschool.repository.projection.LeaveApplicantProjection;
import com.example.evergreenschool.repository.projection.LeaveCheckProjection;
import com.example.evergreenschool.repository.projection.LeaveDecisionProjection;
import com.example.evergreenschool.repository.projection.LeaveTypeProjection;
import com.example.evergreenschool.repository.projection.LeaveUsageProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.LeaveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveServiceImpl implements LeaveService {

    private static final int MAX_DAYS_BACK = 30;
    private static final BigDecimal HALF_DAY = new BigDecimal("0.5");

    private static final Set<LeaveStatus> PENDING =
            Set.of(LeaveStatus.PENDING_MANAGER, LeaveStatus.PENDING_HR);

    private final LeaveRequestRepository leaveRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final HrmsSettingsRepository settingsRepository;
    private final StaffAttendanceRepository attendanceRepository;


    // MY LEAVE

    @Override
    public MyLeaveBalanceResponse getMyBalance(AuthenticatedUser actor) {

        List<LeaveTypeProjection> types =
                leaveTypeRepository.findBySchool(HrmsErrors.ownSchool(actor));

        // A school that has not set up leave yet
        if (types.isEmpty()) {
            return new MyLeaveBalanceResponse(null, null, List.of());
        }

        LocalDate yearStart = currentYearStart(types);
        LocalDate yearEnd = SchoolCalendar.leaveYearEnd(yearStart);

        return new MyLeaveBalanceResponse(yearStart, yearEnd, balances(types,
                leaveRepository.findUsage(List.of(actor.userId()), yearStart, yearEnd)));
    }

    @Override
    public Page<LeaveRequestResponse> getMyLeaves(AuthenticatedUser actor, Pageable pageable) {

        HrmsErrors.ownSchool(actor);

        return leaveRepository.findByUser(actor.userId(), pageable)
                .map(LeaveRequestResponse::from);
    }


    // APPLY

    @Override
    @Transactional
    public AppliedLeaveResponse applyForMyself(
            ApplyLeaveRequest request, AuthenticatedUser actor) {

        Long schoolId = HrmsErrors.ownSchool(actor);

        if (request.startDate().isBefore(SchoolCalendar.today().minusDays(MAX_DAYS_BACK))) {
            throw HrmsErrors.badRequest("You can apply for at most " + MAX_DAYS_BACK
                    + " days back. Please ask HR to apply for you.");
        }

        return apply(schoolId, actor.userId(), request, actor);
    }

    @Override
    @Transactional
    public AppliedLeaveResponse applyForEmployee(
            Long schoolId, ApplyLeaveRequest request, AuthenticatedUser actor) {

        if (request.userId() == null) {
            throw HrmsErrors.badRequest("Please select an employee.");
        }

        return apply(schoolId, request.userId(), request, actor);
    }

    private AppliedLeaveResponse apply(
            Long schoolId, Long userId, ApplyLeaveRequest request, AuthenticatedUser actor) {

        LocalDate start = request.startDate();
        LocalDate end = request.endDate();

        if (start.isAfter(SchoolCalendar.today().plusYears(1))) {
            throw HrmsErrors.badRequest("Leave can start at most one year from today.");
        }

        // Must stay the first query, see lockApplicant
        LeaveApplicantProjection employee = leaveRepository.lockApplicant(userId, schoolId)
                .orElseThrow(() -> HrmsErrors.notFound("The employee was not found."));

        requireEmployed(employee, start, end);

        SchoolCalendar calendar = SchoolCalendar.from(
                settingsRepository.findCalendar(schoolId, start, end));

        LocalDate yearStart =
                SchoolCalendar.leaveYearStart(start, calendar.leaveYearStartMonth());
        LocalDate yearEnd = SchoolCalendar.leaveYearEnd(yearStart);

        LeaveCheckProjection check = leaveRepository.checkLeave(
                        schoolId, userId, employee.getReportingManagerId(),
                        request.leaveTypeId(), start, end, yearStart, yearEnd)
                .orElseThrow(() -> HrmsErrors.badRequest(
                        "The leave type is inactive or does not belong to this school."));

        BigDecimal days = countDays(request, check, calendar, yearEnd);

        requireFree(request, check, days);

        // Without an active manager, the request goes straight to HR
        LeaveStatus status = check.getManagerActive() != 0
                ? LeaveStatus.PENDING_MANAGER : LeaveStatus.PENDING_HR;

        LeaveRequest saved = leaveRepository.save(
                newRequest(schoolId, userId, request, check, days, status, actor));

        log.info("Leave applied. leaveId={}, userId={}, schoolId={}, by={}",
                saved.getId(), userId, schoolId, actor.userId());

        return new AppliedLeaveResponse(
                saved.getId(), userId, check.getTypeName(), start, end,
                saved.isHalfDay(), days, status);
    }

    private void requireEmployed(
            LeaveApplicantProjection employee, LocalDate start, LocalDate end) {

        if (employee.getJoiningDate() != null && start.isBefore(employee.getJoiningDate())) {
            throw HrmsErrors.badRequest("The leave cannot start before the joining date.");
        }

        if (employee.getRelievingDate() != null && end.isAfter(employee.getRelievingDate())) {
            throw HrmsErrors.badRequest("The leave cannot end after the relieving date.");
        }
    }

    private BigDecimal countDays(
            ApplyLeaveRequest request, LeaveCheckProjection type,
            SchoolCalendar calendar, LocalDate yearEnd) {

        LocalDate start = request.startDate();
        LocalDate end = request.endDate();

        if (type.getLongLeave()) {

            if (request.isForHalfDay()) {
                throw HrmsErrors.badRequest(
                        type.getTypeName() + " cannot be taken for half a day.");
            }

            return BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end) + 1);
        }

        if (end.isAfter(yearEnd)) {
            throw HrmsErrors.badRequest("The leave year ends on " + yearEnd
                    + ". Please send a separate request for the days after it.");
        }

        long workingDays = calendar.workingDays(start, end);

        if (workingDays == 0) {
            throw HrmsErrors.badRequest("There is no working day in these dates.");
        }

        return request.isForHalfDay() ? HALF_DAY : BigDecimal.valueOf(workingDays);
    }

    private void requireFree(
            ApplyLeaveRequest request, LeaveCheckProjection check, BigDecimal days) {

        if (check.getOverlapping() != 0) {
            throw HrmsErrors.conflict("There is already a leave request for these dates.");
        }

        if (!request.isForHalfDay() && check.getMarkedPresent() != 0) {
            throw markedPresent();
        }

        if (check.getDaysPerYear() == null) {
            return;
        }

        BigDecimal available = available(check.getDaysPerYear(), check.getUsedDays());

        if (days.compareTo(available) > 0) {
            throw HrmsErrors.conflict("Not enough " + check.getTypeName() + " balance. Requested: "
                    + text(days) + ", available: " + text(available) + ".");
        }
    }

    private LeaveRequest newRequest(
            Long schoolId, Long userId, ApplyLeaveRequest request, LeaveCheckProjection type,
            BigDecimal days, LeaveStatus status, AuthenticatedUser actor) {

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        LeaveRequest leave = new LeaveRequest();
        leave.setSchoolId(schoolId);
        leave.setUserId(userId);
        leave.setLeaveTypeId(request.leaveTypeId());
        leave.setStartDate(request.startDate());
        leave.setEndDate(request.endDate());
        leave.setHalfDay(request.isForHalfDay());
        leave.setDays(days);
        leave.setReason(request.reason().strip());
        leave.setNeedsHrApproval(type.getNeedsHrApproval());
        leave.setStatus(status);
        leave.setCreatedBy(actor.userId());
        leave.setCreatedAt(now);
        leave.setUpdatedAt(now);

        return leave;
    }


    // APPROVE AND REJECT

    @Override
    public Page<LeaveRequestResponse> getApprovals(
            AuthenticatedUser actor, boolean hr, Pageable pageable) {

        return leaveRepository.findWaitingFor(
                        HrmsErrors.ownSchool(actor), actor.userId(), hr, pageable)
                .map(LeaveRequestResponse::from);
    }

    // The same rules as WAITING_FOR in LeaveRequestRepository

    @Override
    @Transactional
    public LeaveStatusResponse decide(
            Long leaveId, LeaveDecisionRequest request, AuthenticatedUser actor, boolean hr) {

        LeaveDecisionProjection leave = lock(leaveId, actor);

        boolean own = leave.getUserId().equals(actor.userId());
        boolean manager = !own && actor.userId().equals(leave.getActiveManagerId());

        // Others must not even learn that the request exists
        if (!own && !manager && !hr) {
            throw leaveNotFound();
        }

        if (own) {
            throw forbidden("You cannot decide your own leave.");
        }

        if (!PENDING.contains(leave.getStatus())) {
            throw alreadyClosed(leave);
        }

        if (leave.getStatus() == LeaveStatus.PENDING_HR && !hr) {
            throw forbidden("This leave is waiting for HR.");
        }

        if (leave.getStatus() == LeaveStatus.PENDING_MANAGER
                && !manager && leave.getActiveManagerId() != null) {
            throw forbidden("This leave is waiting for the reporting manager.");
        }

        String note = request.note() == null || request.note().isBlank()
                ? null : request.note().strip();

        if (request.decision() == LeaveDecision.REJECTED) {
            return close(leaveId, LeaveStatus.REJECTED, note, actor, "Leave rejected.");
        }

        if (leave.getMarkedPresent() != 0) {
            throw markedPresent();
        }

        // Somebody who is both the manager and HR approves only once
        if (leave.getNeedsHrApproval() && !hr) {

            leaveRepository.passToHr(leaveId, actor.userId());

            log.info("Leave passed to HR. leaveId={}, by={}", leaveId, actor.userId());

            return new LeaveStatusResponse(
                    leaveId, LeaveStatus.PENDING_HR, "Approved. HR must approve it too.");
        }

        return close(leaveId, LeaveStatus.APPROVED, note, actor, "Leave approved.");
    }


    // CANCEL

    @Override
    @Transactional
    public LeaveStatusResponse cancel(Long leaveId, AuthenticatedUser actor, boolean hr) {

        LeaveDecisionProjection leave = lock(leaveId, actor);

        boolean own = leave.getUserId().equals(actor.userId());

        if (!own && !hr) {
            throw leaveNotFound();
        }

        boolean approved = leave.getStatus() == LeaveStatus.APPROVED;

        if (!approved && !PENDING.contains(leave.getStatus())) {
            throw alreadyClosed(leave);
        }

        if (own && approved && !leave.getStartDate().isAfter(SchoolCalendar.today())) {
            throw HrmsErrors.conflict(
                    "This leave has already started. Another person from HR can cancel it.");
        }

        return close(leaveId, LeaveStatus.CANCELLED, null, actor, "Leave cancelled.");
    }

    private LeaveDecisionProjection lock(Long leaveId, AuthenticatedUser actor) {

        Long schoolId = actor.itAdmin() ? null : HrmsErrors.ownSchool(actor);

        return leaveRepository.lockForDecision(leaveId, schoolId)
                .orElseThrow(LeaveServiceImpl::leaveNotFound);
    }

    private LeaveStatusResponse close(
            Long leaveId, LeaveStatus status, String note,
            AuthenticatedUser actor, String message) {

        leaveRepository.close(leaveId, status.name(), note, actor.userId());

        log.info("Leave closed. leaveId={}, status={}, by={}", leaveId, status, actor.userId());

        return new LeaveStatusResponse(leaveId, status, message);
    }


    // ALL LEAVES AND BALANCES, FOR HR

    @Override
    public Page<LeaveRequestResponse> getLeaves(
            Long schoolId, Set<LeaveStatus> statuses, Long userId,
            LocalDate from, LocalDate to, Pageable pageable) {

        List<String> names = (statuses == null || statuses.isEmpty()
                ? Arrays.stream(LeaveStatus.values()) : statuses.stream())
                .map(LeaveStatus::name)
                .toList();

        return leaveRepository.findBySchool(schoolId, names, userId, from, to, pageable)
                .map(LeaveRequestResponse::from);
    }

    @Override
    public Page<EmployeeLeaveBalanceResponse> getBalances(Long schoolId, Pageable pageable) {

        LocalDate today = SchoolCalendar.today();

        Page<EmployeeProjection> employees =
                attendanceRepository.findEmployees(schoolId, today, today, pageable);

        List<LeaveTypeProjection> types = employees.isEmpty()
                ? List.of() : leaveTypeRepository.findBySchool(schoolId);

        Map<Long, List<LeaveUsageProjection>> usage = types.isEmpty()
                ? Map.of() : usageByUser(employees, currentYearStart(types));

        return employees.map(employee -> new EmployeeLeaveBalanceResponse(
                employee.getId(),
                employee.getEmployeeCode(),
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getDepartment(),
                employee.getDesignation(),
                employee.getStaffType(),
                balances(types, usage.getOrDefault(employee.getId(), List.of()))
        ));
    }

    private Map<Long, List<LeaveUsageProjection>> usageByUser(
            Page<EmployeeProjection> employees, LocalDate yearStart) {

        return leaveRepository.findUsage(
                        employees.map(EmployeeProjection::getId).getContent(),
                        yearStart, SchoolCalendar.leaveYearEnd(yearStart))
                .stream()
                .collect(Collectors.groupingBy(LeaveUsageProjection::getUserId));
    }

    private static LocalDate currentYearStart(List<LeaveTypeProjection> types) {
        return SchoolCalendar.leaveYearStart(
                SchoolCalendar.today(), types.get(0).getLeaveYearStartMonth());
    }

    // An inactive leave type is left out

    private static List<LeaveBalanceResponse> balances(
            List<LeaveTypeProjection> types, List<LeaveUsageProjection> usage) {

        Map<Long, LeaveUsageProjection> byType = usage.stream()
                .collect(Collectors.toMap(
                        LeaveUsageProjection::getLeaveTypeId, Function.identity()));

        return types.stream()
                .filter(type -> type.getStatus() == LeaveTypeStatus.ACTIVE)
                .map(type -> balance(type, byType.get(type.getId())))
                .toList();
    }

    private static LeaveBalanceResponse balance(
            LeaveTypeProjection type, LeaveUsageProjection used) {

        BigDecimal approved = used == null ? BigDecimal.ZERO : used.getApprovedDays();
        BigDecimal pending = used == null ? BigDecimal.ZERO : used.getPendingDays();

        return new LeaveBalanceResponse(
                type.getId(),
                type.getTypeName(),
                type.getLongLeave(),
                type.getPaid(),
                type.getDaysPerYear(),
                approved,
                pending,
                type.getDaysPerYear() == null
                        ? null : available(type.getDaysPerYear(), approved.add(pending))
        );
    }

    // Never below zero, also when HR lowers the yearly days later

    private static BigDecimal available(BigDecimal daysPerYear, BigDecimal used) {
        return daysPerYear.subtract(used).max(BigDecimal.ZERO);
    }


    // ERRORS

    private static String text(BigDecimal days) {
        return days.stripTrailingZeros().toPlainString();
    }

    private static ResponseStatusException leaveNotFound() {
        return HrmsErrors.notFound("The leave request was not found.");
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }

    private static ResponseStatusException alreadyClosed(LeaveDecisionProjection leave) {
        return HrmsErrors.conflict(
                "This leave is already " + leave.getStatus().name().toLowerCase() + ".");
    }

    private static ResponseStatusException markedPresent() {
        return HrmsErrors.conflict("The employee was marked present on one of these days. "
                + "HR must correct the attendance first.");
    }
}
