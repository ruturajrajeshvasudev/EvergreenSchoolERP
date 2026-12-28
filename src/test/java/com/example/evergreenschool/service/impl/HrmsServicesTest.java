package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AttendanceMark;
import com.example.evergreenschool.domain.LeaveDecision;
import com.example.evergreenschool.domain.LeaveStatus;
import com.example.evergreenschool.dto.AttendanceTotals;
import com.example.evergreenschool.dto.LeaveDecisionRequest;
import com.example.evergreenschool.repository.HrmsSettingsRepository;
import com.example.evergreenschool.repository.LeaveRequestRepository;
import com.example.evergreenschool.repository.LeaveTypeRepository;
import com.example.evergreenschool.repository.StaffAttendanceRepository;
import com.example.evergreenschool.repository.projection.ApprovedLeaveProjection;
import com.example.evergreenschool.repository.projection.EmployeeProjection;
import com.example.evergreenschool.repository.projection.LeaveDecisionProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HrmsServicesTest {

    private static final Long SCHOOL = 1L;
    private static final Long LEAVE = 50L;

    private static final AuthenticatedUser EMPLOYEE = new AuthenticatedUser(4L, "employee", SCHOOL, false);
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(3L, "manager", SCHOOL, false);
    private static final AuthenticatedUser HR = new AuthenticatedUser(2L, "hr", SCHOOL, false);
    private static final AuthenticatedUser COLLEAGUE = new AuthenticatedUser(9L, "colleague", SCHOOL, false);

    private final LeaveRequestRepository leaves = mock(LeaveRequestRepository.class);

    private final LeaveServiceImpl service = new LeaveServiceImpl(
            leaves, mock(LeaveTypeRepository.class),
            mock(HrmsSettingsRepository.class), mock(StaffAttendanceRepository.class));


    // WHO DECIDES

    @Test
    void managerAloneApprovesOrdinaryLeave() {
        leave(LeaveStatus.PENDING_MANAGER, false, MANAGER.userId());
        assertEquals(LeaveStatus.APPROVED, approve(MANAGER, false));
    }

    @Test
    void maternityNeedsTheManagerAndThenHr() {
        leave(LeaveStatus.PENDING_MANAGER, true, MANAGER.userId());
        assertStatus(403, () -> approve(HR, true));
        assertEquals(LeaveStatus.PENDING_HR, approve(MANAGER, false));

        leave(LeaveStatus.PENDING_HR, true, MANAGER.userId());
        assertStatus(403, () -> approve(MANAGER, false));
        assertEquals(LeaveStatus.APPROVED, approve(HR, true));
    }

    @Test
    void hrDecidesWithoutAnActiveManager() {
        leave(LeaveStatus.PENDING_MANAGER, false, null);
        assertEquals(LeaveStatus.APPROVED, approve(HR, true));
    }

    @Test
    void nobodyDecidesTheirOwnLeaveAndOthersDoNotFindIt() {
        leave(LeaveStatus.PENDING_HR, false, null);
        assertStatus(403, () -> approve(EMPLOYEE, true));
        assertStatus(404, () -> approve(COLLEAGUE, false));
        verify(leaves, never()).close(any(), any(), any(), any());
    }

    private LeaveStatus approve(AuthenticatedUser actor, boolean hr) {
        return service.decide(LEAVE,
                new LeaveDecisionRequest(LeaveDecision.APPROVED, null), actor, hr).status();
    }

    private void leave(LeaveStatus status, boolean needsHr, Long managerId) {

        LeaveDecisionProjection leave = mock(LeaveDecisionProjection.class);
        when(leave.getUserId()).thenReturn(EMPLOYEE.userId());
        when(leave.getStatus()).thenReturn(status);
        when(leave.getNeedsHrApproval()).thenReturn(needsHr);
        when(leave.getActiveManagerId()).thenReturn(managerId);
        when(leave.getMarkedPresent()).thenReturn(0);
        when(leaves.lockForDecision(LEAVE, SCHOOL)).thenReturn(Optional.of(leave));
    }

    private static void assertStatus(int status, org.junit.jupiter.api.function.Executable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action)
                .getStatusCode().value());
    }


    // DATES

    @Test
    void leaveYearStartsInTheChosenMonth() {
        assertEquals(LocalDate.of(2026, 4, 1),
                SchoolCalendar.leaveYearStart(LocalDate.of(2027, 3, 31), 4));
        assertEquals(LocalDate.of(2027, 4, 1),
                SchoolCalendar.leaveYearStart(LocalDate.of(2027, 4, 1), 4));
        assertEquals(LocalDate.of(2028, 2, 29),
                SchoolCalendar.leaveYearEnd(LocalDate.of(2027, 3, 1)));
    }

    @Test
    void monthTotalsAlwaysAddUp() {

        // Monday 7 to Sunday 13 December 2026, with a holiday on Friday
        LocalDate monday = LocalDate.of(2026, 12, 7);
        SchoolCalendar calendar = new SchoolCalendar(
                Set.of(DayOfWeek.SUNDAY), 4, Map.of(monday.plusDays(4), "Founders Day"));

        ApprovedLeaveProjection halfDay = leave(monday.plusDays(1), true);
        ApprovedLeaveProjection fullDay = leave(monday.plusDays(2), false);

        AttendanceTotals totals = new AttendanceMonth(
                mock(EmployeeProjection.class), monday, monday.plusDays(6), calendar,
                Map.of(monday, AttendanceMark.HALF_DAY,
                        monday.plusDays(1), AttendanceMark.PRESENT,
                        monday.plusDays(3), AttendanceMark.PRESENT),
                List.of(halfDay, fullDay)).totals();

        assertEquals(new AttendanceTotals(5, days("2.0"), days("0.5"), days("1.5"), days("1.0")),
                totals);
    }

    private static BigDecimal days(String days) {
        return new BigDecimal(days);
    }

    private static ApprovedLeaveProjection leave(LocalDate date, boolean halfDay) {

        ApprovedLeaveProjection leave = mock(ApprovedLeaveProjection.class);
        when(leave.getStartDate()).thenReturn(date);
        when(leave.getEndDate()).thenReturn(date);
        when(leave.getHalfDay()).thenReturn(halfDay);
        return leave;
    }
}
