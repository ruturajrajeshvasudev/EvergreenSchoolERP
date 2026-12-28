package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.AcademicYearStatus;
import com.example.evergreenschool.domain.PeriodType;
import com.example.evergreenschool.dto.SchoolTimingRequest;
import com.example.evergreenschool.dto.TimetableSlotRequest;
import com.example.evergreenschool.repository.AcademicYearRepository;
import com.example.evergreenschool.repository.TimetablePeriodRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.ClassTimetableProjection;
import com.example.evergreenschool.repository.projection.LockedPeriodProjection;
import com.example.evergreenschool.repository.projection.TimetableClashProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TimetableServicesTest {

    private static final long CLASS_TEACHER = 21L;
    private static final long SOMEBODY = 22L;

    private final TimetablePeriodRepository periods = mock(TimetablePeriodRepository.class);
    private final TimetableSlotRepository slots = mock(TimetableSlotRepository.class);
    private final AcademicErrors errors = new AcademicErrors(mock(AcademicYearRepository.class));
    private final JsonMapper json = new JsonMapper();

    private final SchoolTimingServiceImpl timings =
            new SchoolTimingServiceImpl(periods, slots, errors, json);
    private final TimetableServiceImpl timetable = new TimetableServiceImpl(
            slots, periods, new TimetableClashes(periods, slots), errors, json);

    // Class 5 A in Room 101, with subject 7 that has a teacher, and period 1

    @BeforeEach
    void oneClass() {

        ClassTimetableProjection row = mock(ClassTimetableProjection.class);
        when(row.getClassName()).thenReturn("Class 5");
        when(row.getClassRoom()).thenReturn("Room 101");
        when(row.getYearStatus()).thenReturn(AcademicYearStatus.CURRENT);
        when(row.getClassTeacherId()).thenReturn(CLASS_TEACHER);
        when(row.getSubjectId()).thenReturn(7L);
        when(row.getSubjectName()).thenReturn("Maths");
        when(row.getTeacherId()).thenReturn(SOMEBODY);
        when(slots.findByClass(1L, 5L)).thenReturn(List.of(row));

        LockedPeriodProjection period = mock(LockedPeriodProjection.class);
        when(period.getPeriodId()).thenReturn(1L);
        when(period.getPeriodType()).thenReturn(PeriodType.PERIOD);
        when(periods.lockPeriodsOfClass(1L, 5L)).thenReturn(List.of(period));
    }

    @Test
    void onlyTheClassTeacherAndTheSuperAdminChangeATimetable() {
        assertStatus(403, () -> add(SOMEBODY, false, "Lab"));
        verify(slots, never()).addSlots(anyLong(), anyLong(), any(), anyLong());
        add(CLASS_TEACHER, false, "Lab");
        add(SOMEBODY, true, "Lab");
        verify(slots).addSlots(eq(1L), eq(5L), contains("\"Lab\""), eq(CLASS_TEACHER));
        verify(slots).addSlots(eq(1L), eq(5L), contains("\"Lab\""), eq(SOMEBODY));
    }

    @Test
    void theRoomOfTheClassIsNotStoredAgain() {
        add(CLASS_TEACHER, false, " room  101 ");
        verify(slots).addSlots(eq(1L), eq(5L), contains("\"room\":null"), eq(CLASS_TEACHER));
    }

    @Test
    void aClashIsRefusedAndSaysWhere() {
        TimetableClashProjection clash = mock(TimetableClashProjection.class);
        when(clash.getDayOfWeek()).thenReturn(DayOfWeek.MONDAY);
        when(clash.getPeriodName()).thenReturn("Period 1");
        when(clash.getSameTeacher()).thenReturn(1);
        when(clash.getFirstName()).thenReturn("Neha");
        when(clash.getLastName()).thenReturn("Shah");
        when(clash.getClassName()).thenReturn("Class 6");
        when(clash.getSectionName()).thenReturn("B");
        when(slots.findClashes(5L)).thenReturn(List.of(clash));
        assertEquals("The timetable has a clash. Monday, Period 1: Neha Shah already teaches Class 6 B.",
                assertStatus(409, () -> add(CLASS_TEACHER, false, null)).getReason());
    }

    @Test
    void wrongSchoolTimingsNeverReachTheDatabase() {
        assertEquals("Lunch is outside the school time 08:00 to 14:00.",
                refused(period("Lunch", PeriodType.BREAK, 13, 15)));
        assertEquals("Period 1 and Period 2 overlap.", refused(
                period("Period 2", PeriodType.PERIOD, 9, 11),
                period("Period 1", PeriodType.PERIOD, 8, 10)));
        assertEquals("Please add at least one period.",
                refused(period("Lunch", PeriodType.BREAK, 11, 12)));
        verifyNoInteractions(periods);
    }

    private void add(long userId, boolean superAdmin, String room) {
        timetable.addSlots(1L, 5L, userId, superAdmin,
                List.of(new TimetableSlotRequest(7L, DayOfWeek.MONDAY, 1L, room)));
    }

    private String refused(SchoolTimingRequest.Period... day) {
        clearInvocations(periods);
        return assertStatus(400, () -> timings.createTiming(1L, null, 9L, new SchoolTimingRequest(
                LocalTime.of(8, 0), LocalTime.of(14, 0), Arrays.asList(day)))).getReason();
    }

    private static SchoolTimingRequest.Period period(
            String name, PeriodType type, int startHour, int endHour) {
        return new SchoolTimingRequest.Period(
                null, type, name, LocalTime.of(startHour, 0), LocalTime.of(endHour, 0));
    }

    private static ResponseStatusException assertStatus(int status, Executable call) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, call);
        assertEquals(status, exception.getStatusCode().value());
        return exception;
    }
}
