package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AttendanceDayStatus;
import com.example.evergreenschool.domain.AttendanceMark;
import com.example.evergreenschool.dto.AttendanceSheetResponse;
import com.example.evergreenschool.dto.MonthlyAttendanceResponse;
import com.example.evergreenschool.dto.MyAttendanceResponse;
import com.example.evergreenschool.dto.SaveAttendanceRequest;
import com.example.evergreenschool.repository.HrmsSettingsRepository;
import com.example.evergreenschool.repository.LeaveRequestRepository;
import com.example.evergreenschool.repository.StaffAttendanceRepository;
import com.example.evergreenschool.repository.projection.ApprovedLeaveProjection;
import com.example.evergreenschool.repository.projection.AttendanceMarkProjection;
import com.example.evergreenschool.repository.projection.AttendanceSheetProjection;
import com.example.evergreenschool.repository.projection.EmployeeProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.StaffAttendanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StaffAttendanceServiceImpl implements StaffAttendanceService {

    // SQL does not allow an empty IN list, and no user has ID 0
    private static final Set<Long> NOBODY = Set.of(0L);

    private final StaffAttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRepository;
    private final HrmsSettingsRepository settingsRepository;


    // THE SHEET OF ONE DAY

    @Override
    public AttendanceSheetResponse getSheet(Long schoolId, LocalDate date) {

        LocalDate day = date != null ? date : SchoolCalendar.today();

        String dayOff = findCalendar(schoolId, day, day).dayOff(day);

        return new AttendanceSheetResponse(day, dayOff,
                attendanceRepository.findSheet(schoolId, day, day).stream()
                        .map(row -> toEmployee(row, dayOff))
                        .toList());
    }

    private AttendanceSheetResponse.Employee toEmployee(
            AttendanceSheetProjection row, String dayOff) {

        AttendanceDayStatus status = isOnFullLeave(row) && dayOff == null
                ? AttendanceDayStatus.ON_LEAVE : AttendanceMonth.status(row.getMark());

        return new AttendanceSheetResponse.Employee(
                row.getId(),
                row.getEmployeeCode(),
                name(row),
                row.getDepartment(),
                row.getDesignation(),
                row.getStaffType(),
                status,
                row.getLeaveType(),
                Boolean.TRUE.equals(row.getHalfDayLeave())
        );
    }


    // SAVE. Either everybody is saved or nobody.

    @Override
    @Transactional
    public void save(Long schoolId, Long userId, SaveAttendanceRequest request) {

        LocalDate date = request.date();

        if (date.isAfter(SchoolCalendar.today())) {
            throw HrmsErrors.badRequest("Attendance cannot be marked for a future date.");
        }

        String dayOff = findCalendar(schoolId, date, date).dayOff(date);

        if (dayOff != null) {
            throw HrmsErrors.conflict(
                    "Attendance cannot be marked on a day off: " + dayOff + ".");
        }

        Map<Long, AttendanceMark> marks = request.entries().stream()
                .collect(Collectors.toMap(
                        SaveAttendanceRequest.Entry::userId,
                        SaveAttendanceRequest.Entry::status));

        requireMarkable(marks, attendanceRepository.findSheetOf(
                schoolId, date, date, marks.keySet()));

        attendanceRepository.saveMarks(
                schoolId, date, marks.keySet(),
                markedAs(AttendanceMark.ABSENT, marks),
                markedAs(AttendanceMark.HALF_DAY, marks),
                userId);

        log.info("Staff attendance saved. schoolId={}, date={}, employees={}, by={}",
                schoolId, date, marks.size(), userId);
    }

    private void requireMarkable(
            Map<Long, AttendanceMark> marks, List<AttendanceSheetProjection> employees) {

        Set<Long> missing = new HashSet<>(marks.keySet());

        for (AttendanceSheetProjection employee : employees) {

            missing.remove(employee.getId());

            if (isOnFullLeave(employee)) {
                throw HrmsErrors.conflict(name(employee)
                        + " is on approved leave. Cancel the leave first if they came to work.");
            }

            if (Boolean.TRUE.equals(employee.getHalfDayLeave())
                    && marks.get(employee.getId()) == AttendanceMark.HALF_DAY) {
                throw HrmsErrors.badRequest(name(employee)
                        + " is on half-day leave. Please mark the other half present or absent.");
            }
        }

        if (!missing.isEmpty()) {
            throw HrmsErrors.badRequest(
                    "These employees were not working at this school on this date: "
                            + missing.stream().sorted().map(String::valueOf)
                            .collect(Collectors.joining(", ")) + ".");
        }
    }

    private static Set<Long> markedAs(AttendanceMark status, Map<Long, AttendanceMark> marks) {

        Set<Long> userIds = marks.entrySet().stream()
                .filter(entry -> entry.getValue() == status)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());

        return userIds.isEmpty() ? NOBODY : userIds;
    }


    // MONTHLY REPORT

    @Override
    public Page<MonthlyAttendanceResponse> getReport(
            Long schoolId, YearMonth month, Pageable pageable) {

        LocalDate from = firstDay(month);
        LocalDate to = lastDay(from);

        SchoolCalendar calendar = findCalendar(schoolId, from, to);

        Page<EmployeeProjection> employees =
                attendanceRepository.findEmployees(schoolId, from, to, pageable);

        Map<Long, AttendanceMonth> months =
                combine(employees.getContent(), from, to, calendar);

        return employees.map(employee -> new MonthlyAttendanceResponse(
                employee.getId(),
                employee.getEmployeeCode(),
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getDepartment(),
                employee.getDesignation(),
                employee.getStaffType(),
                months.get(employee.getId()).totals()
        ));
    }


    // MY ATTENDANCE

    @Override
    public MyAttendanceResponse getMyAttendance(AuthenticatedUser actor, YearMonth month) {

        Long schoolId = HrmsErrors.ownSchool(actor);

        LocalDate from = firstDay(month);
        LocalDate to = lastDay(from);

        EmployeeProjection employee = attendanceRepository.findEmployee(actor.userId())
                .orElseThrow(() -> HrmsErrors.notFound("User not found."));

        AttendanceMonth result = combine(
                List.of(employee), from, to, findCalendar(schoolId, from, to))
                .get(employee.getId());

        return new MyAttendanceResponse(YearMonth.from(from), result.totals(), result.days());
    }


    // Two queries for all employees together

    private Map<Long, AttendanceMonth> combine(
            List<EmployeeProjection> employees, LocalDate from, LocalDate to,
            SchoolCalendar calendar) {

        if (employees.isEmpty()) {
            return Map.of();
        }

        List<Long> userIds = employees.stream().map(EmployeeProjection::getId).toList();

        Map<Long, Map<LocalDate, AttendanceMark>> marks =
                attendanceRepository.findMarks(userIds, from, to).stream()
                        .collect(Collectors.groupingBy(
                                AttendanceMarkProjection::getUserId,
                                Collectors.toMap(
                                        AttendanceMarkProjection::getAttendanceDate,
                                        AttendanceMarkProjection::getStatus)));

        Map<Long, List<ApprovedLeaveProjection>> leaves =
                leaveRepository.findApproved(userIds, from, to).stream()
                        .collect(Collectors.groupingBy(ApprovedLeaveProjection::getUserId));

        return employees.stream().collect(Collectors.toMap(
                EmployeeProjection::getId,
                employee -> new AttendanceMonth(
                        employee, from, to, calendar,
                        marks.getOrDefault(employee.getId(), Map.of()),
                        leaves.getOrDefault(employee.getId(), List.of()))));
    }


    // HELPERS

    private SchoolCalendar findCalendar(Long schoolId, LocalDate from, LocalDate to) {
        return SchoolCalendar.from(settingsRepository.findCalendar(schoolId, from, to));
    }

    private static LocalDate firstDay(YearMonth month) {

        YearMonth current = YearMonth.from(SchoolCalendar.today());

        if (month != null && month.isAfter(current)) {
            throw HrmsErrors.badRequest("Please select this month or an earlier one.");
        }

        return (month != null ? month : current).atDay(1);
    }

    // This month is counted only up to today

    private static LocalDate lastDay(LocalDate firstDay) {

        LocalDate end = YearMonth.from(firstDay).atEndOfMonth();
        LocalDate today = SchoolCalendar.today();

        return end.isAfter(today) ? today : end;
    }

    private static boolean isOnFullLeave(AttendanceSheetProjection employee) {
        return Boolean.FALSE.equals(employee.getHalfDayLeave());
    }

    private static String name(AttendanceSheetProjection employee) {
        return employee.getFirstName() + " " + employee.getLastName();
    }
}
