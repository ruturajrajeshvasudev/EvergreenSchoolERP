package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class ClassAttendanceApiTest extends ApiTest {

    private TestSchool school;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
    }

    private record Room(Person teacher, long classId, List<Long> students) {
        String path() {
            return "/api/v1/attendance/classes/" + classId;
        }
    }

    private Room room() {
        Person teacher = school.staff();
        long classId = school.schoolClass("Room " + next(), null, teacher.id());
        return new Room(teacher, classId, List.of(school.student(classId, "1"),
                school.student(classId, "2"), school.student(classId, "3")));
    }

    private static Map<String, Object> day(LocalDate date, List<Long> present, List<Long> absent) {
        return body("date", date.toString(), "presentStudentIds", present,
                "absentStudentIds", absent);
    }

    @Test
    void submitAndCorrectADay() {
        Room room = room();
        List<Long> s = room.students;
        String token = room.teacher.token();
        Reply before = get(token, room.path() + "/students?date=" + lastWorkingDay()).expect(200);
        assertThat(before.at("/attendanceSubmitted").asBoolean()).isFalse();
        assertThat(before.at("/students").size()).isEqualTo(3);

        Reply saved = put(token, room.path(), day(lastWorkingDay(), s.subList(0, 2), s.subList(2, 3)))
                .expect(200);
        assertThat(saved.at("/absentCount").asInt()).isEqualTo(1);
        put(token, room.path(), day(lastWorkingDay(), s.subList(1, 3), s.subList(0, 1))).expect(200);
        Reply after = get(token, room.path() + "/students?date=" + lastWorkingDay()).expect(200);
        assertThat(after.at("/attendanceSubmitted").asBoolean()).isTrue();
        assertThat(after.at("/students").findValuesAsString("status"))
                .containsExactly("ABSENT", "PRESENT", "PRESENT");
        assertThat(number("SELECT COUNT(*) FROM student_absences WHERE class_id = ?", room.classId))
                .isEqualTo(1);
    }

    @Test
    void theWholeClassMustBeMarked() {
        Room room = room();
        List<Long> s = room.students;
        String token = room.teacher.token();
        LocalDate day = lastWorkingDay();
        put(token, room.path(), day(day, s.subList(0, 2), List.of())).error(409, "Missing");
        put(token, room.path(), day(day, s, List.of(NOWHERE))).error(400, "not in this class");
        put(token, room.path(), day(day, s, s.subList(0, 1))).invalid("everyStudentOnce");
        put(token, room.path(), day(day, null, List.of())).invalid("presentStudentIds");
        put(token, room.path(), day(today().plusDays(1), s, List.of())).error(400, "future");
        put(token, room.path(), day(school.yearStart.minusDays(1), s, List.of()))
                .error(400, "academic year");
        put(token, room.path(), day(today().with(java.time.temporal.TemporalAdjusters
                .previous(DayOfWeek.SUNDAY)), s, List.of())).error(409, "day off");
        assertThat(number("SELECT COUNT(*) FROM class_attendance WHERE class_id = ?", room.classId))
                .isZero();
    }

    @Test
    void onlyTheClassTeacher() {
        Room room = room();
        Room other = room();
        get(other.teacher.token(), room.path() + "/students").error(403, "not the class teacher");
        // Also not the head of the school
        get(school.head.token(), room.path() + "/students").expect(403);
        get(room.teacher.token(), "/api/v1/attendance/classes/" + NOWHERE + "/students").expect(403);
        TestSchool without = new TestSchool(this, "ACADEMIC_MGMT");
        long classId = without.schoolClass("Class 1", null, without.head.id());
        get(without.head.token(), "/api/v1/attendance/classes/" + classId + "/students")
                .error(403, "Attendance module");
    }

    @Test
    void aStudentWhoLeftIsNotMarkedButStaysOnOldDays() {
        Room room = room();
        String token = room.teacher.token();
        put(token, room.path(), day(lastWorkingDay(), room.students, List.of())).expect(200);
        patch(school.head.token(), school.students() + "/" + room.students.get(0) + "/status",
                body("status", "TRANSFERRED")).expect(200);
        assertThat(get(token, room.path() + "/students?date=" + lastWorkingDay()).at("/students").size())
                .isEqualTo(3);
        LocalDate earlier = lastWorkingDay().minusDays(
                lastWorkingDay().minusDays(1).getDayOfWeek() == DayOfWeek.SUNDAY ? 2 : 1);
        assertThat(get(token, room.path() + "/students?date=" + earlier).expect(200)
                .at("/students").size()).isEqualTo(2);
    }

    @Test
    void twoSubmitsAtTheSameMoment() throws Exception {
        Room room = room();
        List<Long> s = room.students;
        List<Callable<Reply>> calls = List.of(
                () -> put(room.teacher.token(), room.path(), day(lastWorkingDay(), s, List.of())),
                () -> put(room.teacher.token(), room.path(), day(lastWorkingDay(), List.of(), s)));
        List<Reply> replies = together(calls);
        replies.forEach(reply -> reply.expect(200));
        assertThat(number("SELECT COUNT(*) FROM student_absences WHERE class_id = ?", room.classId))
                .as("one of the two, never a mixture").isIn(0L, 3L);
    }
}
