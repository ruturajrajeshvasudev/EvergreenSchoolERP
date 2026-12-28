package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.repository.projection.SchoolCalendarProjection;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The weekly offs, holidays and leave year of one school. Holidays are known
 * only for the dates that were asked from the database.
 */
record SchoolCalendar(
        Set<DayOfWeek> weeklyOffs, int leaveYearStartMonth, Map<LocalDate, String> holidays) {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    // The server may run in another time zone
    static LocalDate today() {
        return LocalDate.now(INDIA);
    }

    static SchoolCalendar from(List<SchoolCalendarProjection> rows) {

        if (rows.isEmpty()) {
            throw HrmsErrors.schoolNotFound();
        }

        Map<LocalDate, String> holidays = new HashMap<>();

        for (SchoolCalendarProjection row : rows) {
            if (row.getHolidayDate() != null) {
                holidays.put(row.getHolidayDate(), row.getHolidayName());
            }
        }

        return new SchoolCalendar(
                parseDays(rows.get(0).getWeeklyOffs()),
                rows.get(0).getLeaveYearStartMonth(),
                holidays);
    }

    static Set<DayOfWeek> parseDays(String days) {

        return Arrays.stream(days.split(","))
                .filter(day -> !day.isBlank())
                .map(DayOfWeek::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
    }

    static LocalDate leaveYearStart(LocalDate date, int startMonth) {

        LocalDate start = LocalDate.of(date.getYear(), startMonth, 1);

        return start.isAfter(date) ? start.minusYears(1) : start;
    }

    static LocalDate leaveYearEnd(LocalDate yearStart) {
        return yearStart.plusYears(1).minusDays(1);
    }

    // The name of the holiday, "Weekly off", or null on a working day

    String dayOff(LocalDate date) {

        return dayOff(weeklyOffs, holidays.get(date), date);
    }

    // The same for a single day, when its holiday is already known

    static String dayOff(String weeklyOffs, String holiday, LocalDate date) {
        return dayOff(parseDays(weeklyOffs), holiday, date);
    }

    private static String dayOff(Set<DayOfWeek> weeklyOffs, String holiday, LocalDate date) {
        return holiday == null && weeklyOffs.contains(date.getDayOfWeek())
                ? "Weekly off" : holiday;
    }

    long workingDays(LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).filter(date -> dayOff(date) == null).count();
    }
}
