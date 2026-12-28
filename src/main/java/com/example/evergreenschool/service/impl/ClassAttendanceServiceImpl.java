package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.ClassStudentsResponse;
import com.example.evergreenschool.dto.ClassTeacherOfResponse;
import com.example.evergreenschool.dto.SubmitClassAttendanceRequest;
import com.example.evergreenschool.dto.SubmitClassAttendanceResponse;
import com.example.evergreenschool.repository.ClassAttendanceRepository;
import com.example.evergreenschool.repository.projection.ClassAttendanceProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.ClassAttendanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClassAttendanceServiceImpl implements ClassAttendanceService {

    // SQL does not allow an empty IN list, and no student has ID 0
    private static final Set<Long> NOBODY = Set.of(0L);

    private final ClassAttendanceRepository attendanceRepository;


    // THE STUDENTS OF ONE CLASS

    @Override
    public ClassStudentsResponse getStudents(
            AuthenticatedUser actor, Long classId, LocalDate date) {

        LocalDate today = SchoolCalendar.today();
        LocalDate day = date != null ? date : today;

        requireNotFuture(day, today);

        List<ClassAttendanceProjection> rows = attendanceRepository.findSheet(
                classId, HrmsErrors.ownSchool(actor), actor.userId(), day, today);

        ClassAttendanceProjection details = requireAccess(rows, actor, classId);

        // Without a date the list always opens, also when the current year is already
        // over and the next one is not yet set
        if (date != null) {
            requireInYear(details, day);
        }

        return new ClassStudentsResponse(
                new ClassTeacherOfResponse(
                        details.getClassId(),
                        details.getClassName(),
                        details.getSectionName(),
                        details.getAcademicYearId(),
                        details.getYearName()),
                day,
                dayOff(details, day),
                details.getSubmitted() != 0,
                students(rows)
                        .map(row -> new ClassStudentsResponse.Student(
                                row.getStudentId(),
                                row.getRollNumber(),
                                name(row),
                                row.getStatus()))
                        .toList());
    }


    // SUBMIT, OR CORRECT, ONE DAY. Either everybody is saved or nobody.

    // READ_COMMITTED: with MySQL's default, two classes corrected at the same moment
    // can lock each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SubmitClassAttendanceResponse submit(
            AuthenticatedUser actor, Long classId, SubmitClassAttendanceRequest request) {

        LocalDate day = request.date();
        LocalDate today = SchoolCalendar.today();
        Long schoolId = HrmsErrors.ownSchool(actor);

        requireNotFuture(day, today);

        List<ClassAttendanceProjection> rows = attendanceRepository.findSheetForUpdate(
                classId, schoolId, actor.userId(), day, today);

        ClassAttendanceProjection details = requireAccess(rows, actor, classId);

        requireInYear(details, day);

        String dayOff = dayOff(details, day);

        if (dayOff != null) {
            throw HrmsErrors.conflict(
                    "Attendance cannot be marked on a day off: " + dayOff + ".");
        }

        Set<Long> absent = request.absentStudentIds();
        Set<Long> submitted = new TreeSet<>(request.presentStudentIds());
        submitted.addAll(absent);

        requireWholeClass(rows, submitted);

        // The check above allows only IDs of this class to get here
        int saved = attendanceRepository.saveDay(
                classId, day, schoolId, submitted.toString(), actor.userId());

        // 1 means a new day, which has no absences to remove
        if (saved != 1) {
            attendanceRepository.deleteOtherAbsences(
                    classId, day, absent.isEmpty() ? NOBODY : absent);
        }

        if (!absent.isEmpty()) {
            attendanceRepository.addAbsences(
                    classId, day, schoolId, absent, actor.userId());
        }

        log.info("Class attendance saved. schoolId={}, classId={}, date={}, students={}, "
                        + "absent={}, by={}",
                schoolId, classId, day, submitted.size(), absent.size(), actor.userId());

        return new SubmitClassAttendanceResponse(
                "Attendance saved successfully.", classId, day,
                submitted.size() - absent.size(), absent.size());
    }


    // CHECKS

    // The same answer for a class of somebody else, of another school, and one that does
    // not exist, so that nobody can find out which IDs exist

    private ClassAttendanceProjection requireAccess(
            List<ClassAttendanceProjection> rows, AuthenticatedUser actor, Long classId) {

        if (rows.isEmpty()) {

            log.warn("Class attendance refused: not the class teacher. userId={}, classId={}",
                    actor.userId(), classId);
            throw forbidden("You are not the class teacher of this class.");
        }

        if (rows.get(0).getAttendanceEnabled() == 0) {
            throw forbidden("Your school does not have the Attendance module.");
        }

        return rows.get(0);
    }

    private static void requireNotFuture(LocalDate day, LocalDate today) {

        if (day.isAfter(today)) {
            throw HrmsErrors.badRequest("Attendance cannot be marked for a future date.");
        }
    }

    private static void requireInYear(ClassAttendanceProjection details, LocalDate day) {

        if (day.isBefore(details.getYearStart()) || day.isAfter(details.getYearEnd())) {
            throw HrmsErrors.badRequest("The date is not in the academic year "
                    + details.getYearName() + ".");
        }
    }

    // Everybody must be marked, because who is not absent counts as present

    private static void requireWholeClass(
            List<ClassAttendanceProjection> rows, Set<Long> submitted) {

        List<ClassAttendanceProjection> students = students(rows).toList();

        if (students.isEmpty()) {
            throw HrmsErrors.conflict("This class had no students on this date.");
        }

        Set<Long> unknown = new TreeSet<>(submitted);
        students.forEach(student -> unknown.remove(student.getStudentId()));

        if (!unknown.isEmpty()) {
            throw HrmsErrors.badRequest("These students were not in this class on this date: "
                    + unknown.stream().map(String::valueOf)
                    .collect(Collectors.joining(", ")) + ".");
        }

        List<String> missing = students.stream()
                .filter(student -> !submitted.contains(student.getStudentId()))
                .map(ClassAttendanceServiceImpl::name)
                .toList();

        if (!missing.isEmpty()) {
            throw HrmsErrors.conflict("Please mark every student of the class. Missing: "
                    + String.join(", ", missing) + ".");
        }
    }


    // HELPERS

    private static Stream<ClassAttendanceProjection> students(
            List<ClassAttendanceProjection> rows) {
        return rows.stream().filter(row -> row.getStudentId() != null);
    }

    private static String dayOff(ClassAttendanceProjection details, LocalDate day) {
        return SchoolCalendar.dayOff(
                details.getWeeklyOffs(), details.getHolidayName(), day);
    }

    private static String name(ClassAttendanceProjection student) {
        return Stream.of(student.getFirstName(), student.getMiddleName(), student.getLastName())
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" "));
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }
}
