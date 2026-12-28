package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AttendanceDayStatus;
import com.example.evergreenschool.domain.AttendanceMark;
import com.example.evergreenschool.dto.AttendanceTotals;
import com.example.evergreenschool.dto.MyAttendanceResponse.Day;
import com.example.evergreenschool.repository.projection.ApprovedLeaveProjection;
import com.example.evergreenschool.repository.projection.EmployeeProjection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Combines the marks, approved leaves and days off of one employee. A day off
 * wins over everything, then a full-day leave, then the mark of HR.
 */
final class AttendanceMonth {

    private final List<Day> days = new ArrayList<>();

    private int workingDays;

    // Counted in half days, so that no decimals are needed
    private int present;
    private int absent;
    private int leave;
    private int notMarked;

    AttendanceMonth(
            EmployeeProjection employee, LocalDate from, LocalDate to, SchoolCalendar calendar,
            Map<LocalDate, AttendanceMark> marks, List<ApprovedLeaveProjection> leaves) {

        LocalDate joining = employee.getJoiningDate();
        LocalDate relieving = employee.getRelievingDate();

        LocalDate first = joining != null && joining.isAfter(from) ? joining : from;
        LocalDate last = relieving != null && relieving.isBefore(to) ? relieving : to;

        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            days.add(add(date, calendar, marks.get(date), leaveOn(date, leaves)));
        }
    }

    private Day add(
            LocalDate date, SchoolCalendar calendar,
            AttendanceMark mark, ApprovedLeaveProjection approved) {

        String dayOff = calendar.dayOff(date);

        if (dayOff != null) {
            return new Day(date,
                    calendar.holidays().containsKey(date)
                            ? AttendanceDayStatus.HOLIDAY : AttendanceDayStatus.WEEKLY_OFF,
                    dayOff, false);
        }

        workingDays++;

        if (approved != null && !approved.getHalfDay()) {
            leave += 2;
            return new Day(date, AttendanceDayStatus.ON_LEAVE, approved.getLeaveType(), false);
        }

        boolean halfDayLeave = approved != null;
        int rest = halfDayLeave ? 1 : 2;

        if (halfDayLeave) {
            leave++;
        }

        if (mark == null) {
            notMarked += rest;
        } else if (mark == AttendanceMark.ABSENT) {
            absent += rest;
        } else if (mark == AttendanceMark.PRESENT || halfDayLeave) {
            present += rest;
        } else {
            present++;
            absent++;
        }

        return new Day(date, status(mark),
                halfDayLeave ? approved.getLeaveType() : null, halfDayLeave);
    }

    static AttendanceDayStatus status(AttendanceMark mark) {
        return mark == null
                ? AttendanceDayStatus.NOT_MARKED
                : AttendanceDayStatus.valueOf(mark.name());
    }

    private static ApprovedLeaveProjection leaveOn(
            LocalDate date, List<ApprovedLeaveProjection> leaves) {

        return leaves.stream()
                .filter(leave -> !leave.getStartDate().isAfter(date)
                        && !leave.getEndDate().isBefore(date))
                .findFirst().orElse(null);
    }

    List<Day> days() {
        return days;
    }

    AttendanceTotals totals() {
        return new AttendanceTotals(
                workingDays, inDays(present), inDays(absent), inDays(leave), inDays(notMarked));
    }

    private static BigDecimal inDays(int halfDays) {
        return BigDecimal.valueOf(halfDays * 5L, 1);
    }
}
