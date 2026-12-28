package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.PeriodType;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.ClassTimetableResponse;
import com.example.evergreenschool.dto.TeacherResponse;
import com.example.evergreenschool.dto.TeacherTimetableResponse;
import com.example.evergreenschool.dto.TimetablePeriodResponse;
import com.example.evergreenschool.dto.TimetableSlotRequest;
import com.example.evergreenschool.repository.TimetablePeriodRepository;
import com.example.evergreenschool.repository.TimetableSlotRepository;
import com.example.evergreenschool.repository.projection.ClassTimetableProjection;
import com.example.evergreenschool.repository.projection.LockedPeriodProjection;
import com.example.evergreenschool.repository.projection.TeacherTimetableProjection;
import com.example.evergreenschool.repository.projection.TimetablePeriodProjection;
import com.example.evergreenschool.service.TimetableService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TimetableServiceImpl implements TimetableService {

    private final TimetableSlotRepository slotRepository;
    private final TimetablePeriodRepository periodRepository;
    private final TimetableClashes clashes;
    private final AcademicErrors errors;
    private final JsonMapper jsonMapper;


    // THE WEEK OF ONE CLASS

    @Override
    public ClassTimetableResponse getClassTimetable(
            Long schoolId, Long classId, Long userId, boolean editsEveryClass) {

        List<ClassTimetableProjection> rows = findClass(schoolId, classId);
        ClassTimetableProjection details = rows.get(0);

        List<TimetablePeriodResponse> periods = SchoolTimingServiceImpl.toPeriods(
                periodRepository.findTiming(schoolId, details.getAcademicYearId()));

        return new ClassTimetableResponse(
                details.getClassId(),
                details.getClassName(),
                details.getSectionName(),
                details.getClassRoom(),
                details.getAcademicYearId(),
                details.getYearName(),
                teacher(
                        details.getClassTeacherId(),
                        details.getClassTeacherCode(),
                        details.getClassTeacherFirstName(),
                        details.getClassTeacherLastName(),
                        details.getClassTeacherStatus()),
                mayEdit(details, userId, editsEveryClass)
                        && !AcademicErrors.isArchived(details.getYearStatus()),
                periods,
                subjectsById(rows).values().stream()
                        .map(row -> new ClassTimetableResponse.Subject(
                                row.getSubjectId(),
                                row.getSubjectName(),
                                row.getSubjectCode(),
                                teacherOf(row)))
                        .toList(),
                rows.stream()
                        .filter(row -> row.getSlotId() != null)
                        .map(row -> new ClassTimetableResponse.Slot(
                                row.getSlotId(),
                                row.getDayOfWeek(),
                                row.getPeriodId(),
                                row.getSubjectId(),
                                row.getSubjectName(),
                                teacherOf(row),
                                row.getSlotRoom() != null
                                        ? row.getSlotRoom() : row.getClassRoom()))
                        .sorted(byDayAndTime(periods,
                                ClassTimetableResponse.Slot::day,
                                ClassTimetableResponse.Slot::periodId))
                        .toList());
    }


    // THE WEEK OF ONE TEACHER

    @Override
    public TeacherTimetableResponse getTeacherTimetable(
            Long schoolId, Long teacherId, Long yearId) {

        List<TimetablePeriodProjection> timing = periodRepository.findTiming(schoolId, yearId);

        if (timing.isEmpty()) {
            throw errors.yearNotFound(yearId);
        }

        TimetablePeriodProjection year = timing.get(0);

        List<TeacherTimetableProjection> rows = slotRepository.findByTeacher(
                schoolId, teacherId, year.getAcademicYearId());

        if (rows.isEmpty()) {
            throw errors.notFound("The teacher was not found.");
        }

        TeacherTimetableProjection details = rows.get(0);
        List<TimetablePeriodResponse> periods = SchoolTimingServiceImpl.toPeriods(timing);

        return new TeacherTimetableResponse(
                teacher(
                        details.getTeacherId(),
                        details.getEmployeeCode(),
                        details.getFirstName(),
                        details.getLastName(),
                        details.getTeacherStatus()),
                year.getAcademicYearId(),
                year.getYearName(),
                periods,
                rows.stream()
                        .filter(row -> row.getSlotId() != null)
                        .map(row -> new TeacherTimetableResponse.Slot(
                                row.getSlotId(),
                                row.getDayOfWeek(),
                                row.getPeriodId(),
                                row.getSubjectId(),
                                row.getSubjectName(),
                                row.getClassId(),
                                row.getClassName(),
                                row.getSectionName(),
                                row.getRoom()))
                        .sorted(byDayAndTime(periods,
                                TeacherTimetableResponse.Slot::day,
                                TeacherTimetableResponse.Slot::periodId))
                        .toList());
    }


    // ADD LESSONS: one or many, all or nothing

    // READ_COMMITTED: after waiting for the lock, the checks must see what the other
    // request has just saved

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void addSlots(
            Long schoolId, Long classId, Long userId, boolean editsEveryClass,
            List<TimetableSlotRequest> slots) {

        EditableClass editable = openForEdit(schoolId, classId, userId, editsEveryClass);
        List<TimetableSlotRequest> checked = new ArrayList<>(slots.size());

        for (TimetableSlotRequest slot : slots) {
            checked.add(editable.check(slot, null));
        }

        slotRepository.addSlots(
                schoolId, classId, jsonMapper.writeValueAsString(checked), userId);
        clashes.refuseClashes(classId);

        log.info("Timetable lessons added. schoolId={}, classId={}, lessons={}, by={}",
                schoolId, classId, slots.size(), userId);
    }


    // CHANGE ONE LESSON

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateSlot(
            Long schoolId, Long classId, Long slotId, Long userId, boolean editsEveryClass,
            TimetableSlotRequest request) {

        EditableClass editable = openForEdit(schoolId, classId, userId, editsEveryClass);
        editable.requireSlot(slotId);
        TimetableSlotRequest slot = editable.check(request, slotId);

        slotRepository.updateSlot(
                classId, slotId, slot.subjectId(), slot.day().name(),
                slot.periodId(), slot.room(), userId);
        clashes.refuseClashes(classId);

        log.info("Timetable lesson updated. slotId={}, classId={}, by={}",
                slotId, classId, userId);
    }


    // REMOVE ONE LESSON

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteSlot(
            Long schoolId, Long classId, Long slotId, Long userId, boolean editsEveryClass) {

        openForEdit(schoolId, classId, userId, editsEveryClass).requireSlot(slotId);
        slotRepository.deleteSlot(classId, slotId);

        log.info("Timetable lesson deleted. slotId={}, classId={}, by={}",
                slotId, classId, userId);
    }


    // CHECKS

    // The only place that says who may change the timetable of a class

    private static boolean mayEdit(
            ClassTimetableProjection details, Long userId, boolean editsEveryClass) {
        return editsEveryClass || userId.equals(details.getClassTeacherId());
    }

    private EditableClass openForEdit(
            Long schoolId, Long classId, Long userId, boolean editsEveryClass) {

        List<LockedPeriodProjection> periods = clashes.lockPeriods(schoolId, classId);
        List<ClassTimetableProjection> rows = findClass(schoolId, classId);
        ClassTimetableProjection details = rows.get(0);

        if (!mayEdit(details, userId, editsEveryClass)) {
            log.warn("Timetable change refused: not the class teacher. userId={}, classId={}",
                    userId, classId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the class teacher and the Super Admin can change this timetable.");
        }

        if (AcademicErrors.isArchived(details.getYearStatus())) {
            throw errors.archived();
        }

        if (periods.isEmpty()) {
            throw errors.conflict("The Super Admin has not set the school timings yet.");
        }

        return new EditableClass(rows, periods);
    }

    private List<ClassTimetableProjection> findClass(Long schoolId, Long classId) {

        List<ClassTimetableProjection> rows = slotRepository.findByClass(schoolId, classId);

        if (rows.isEmpty()) {
            throw errors.notFound("The class was not found.");
        }

        return rows;
    }


    private record Time(DayOfWeek day, Long periodId) {
    }

    /**
     * What is known about the class after the lock. Remembers the checked lessons, so
     * that two lessons of one request cannot have the same time.
     */
    private static final class EditableClass {

        private final ClassTimetableProjection details;
        private final Map<Long, ClassTimetableProjection> subjects;
        private final Map<Long, PeriodType> periods;
        private final Map<Long, ClassTimetableProjection> slots = new HashMap<>();
        private final Map<Time, String> subjectAt = new HashMap<>();
        private final Map<Time, Long> slotAt = new HashMap<>();

        private EditableClass(
                List<ClassTimetableProjection> rows, List<LockedPeriodProjection> periods) {

            this.details = rows.get(0);
            this.subjects = subjectsById(rows);
            this.periods = periods.stream().collect(Collectors.toMap(
                    LockedPeriodProjection::getPeriodId, LockedPeriodProjection::getPeriodType));

            for (ClassTimetableProjection row : rows) {
                if (row.getSlotId() != null) {
                    Time time = new Time(row.getDayOfWeek(), row.getPeriodId());
                    slots.put(row.getSlotId(), row);
                    slotAt.put(time, row.getSlotId());
                    subjectAt.put(time, row.getSubjectName());
                }
            }
        }

        private void requireSlot(Long slotId) {
            if (!slots.containsKey(slotId)) {
                throw HrmsErrors.notFound("The lesson was not found in this timetable.");
            }
        }

        // slotId is the lesson that is being changed, null for a new one

        private TimetableSlotRequest check(TimetableSlotRequest slot, Long slotId) {

            ClassTimetableProjection subject = subjects.get(slot.subjectId());

            if (subject == null) {
                throw HrmsErrors.badRequest("A subject is not an active subject of this class.");
            }

            if (subject.getTeacherId() == null) {
                throw HrmsErrors.conflict(subject.getSubjectName()
                        + " has no teacher yet. Please select one for the subject first.");
            }

            PeriodType period = periods.get(slot.periodId());

            if (period == null) {
                throw HrmsErrors.badRequest("A period is not in the school timings of this year.");
            }

            if (period == PeriodType.BREAK) {
                throw HrmsErrors.badRequest("A lesson cannot be in a break.");
            }

            Time time = new Time(slot.day(), slot.periodId());
            String taken = subjectAt.get(time);

            if (taken != null && (slotId == null || !slotId.equals(slotAt.get(time)))) {
                throw HrmsErrors.conflict(TimetableClashes.className(
                        details.getClassName(), details.getSectionName())
                        + " already has " + taken + " in this period on "
                        + TimetableClashes.dayName(slot.day()) + ".");
            }

            subjectAt.put(time, subject.getSubjectName());

            return new TimetableSlotRequest(
                    slot.subjectId(), slot.day(), slot.periodId(), otherRoom(slot.room()));
        }

        // The room of the class is not stored again, so that the lessons follow when the
        // class moves to another room

        private String otherRoom(String room) {

            String cleaned = AcademicErrors.cleanToNull(room);

            return cleaned == null || cleaned.equalsIgnoreCase(details.getClassRoom())
                    ? null : cleaned;
        }
    }


    // HELPERS

    // One row per subject, in the order of the query

    private static Map<Long, ClassTimetableProjection> subjectsById(
            List<ClassTimetableProjection> rows) {

        Map<Long, ClassTimetableProjection> subjects = new LinkedHashMap<>();

        for (ClassTimetableProjection row : rows) {
            if (row.getSubjectId() != null) {
                subjects.putIfAbsent(row.getSubjectId(), row);
            }
        }

        return subjects;
    }

    private static TeacherResponse teacherOf(ClassTimetableProjection row) {
        return teacher(row.getTeacherId(), row.getEmployeeCode(),
                row.getFirstName(), row.getLastName(), row.getTeacherStatus());
    }

    private static TeacherResponse teacher(
            Long id, String employeeCode, String firstName, String lastName, UserStatus status) {

        return id == null ? null : new TeacherResponse(
                id, employeeCode, firstName, lastName, status == UserStatus.ACTIVE);
    }

    // The periods are already in the order of the day

    private static <T> Comparator<T> byDayAndTime(
            List<TimetablePeriodResponse> periods,
            Function<T, DayOfWeek> day, Function<T, Long> periodId) {

        List<Long> order = periods.stream().map(TimetablePeriodResponse::id).toList();

        return Comparator.comparing(day)
                .thenComparing(slot -> order.indexOf(periodId.apply(slot)));
    }
}
