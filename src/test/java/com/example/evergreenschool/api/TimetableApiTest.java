package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class TimetableApiTest extends ApiTest {

    private TestSchool school;
    private String token;
    private Person teacher;
    private long classId;
    private long subjectId;
    private long first;
    private long second;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        teacher = school.staff();
        classId = school.schoolClass("Class 5", "A", teacher.id());
        subjectId = school.subject(classId, "Maths", teacher.id());
        post(token, school.timetable() + "/timings", TestSchool.timingBody()).expect(201);
        first = school.period("Period 1");
        second = school.period("Period 2");
    }

    private String slots(long id) {
        return school.timetable() + "/classes/" + id + "/slots";
    }

    private Map<String, Object> slot(long subject, String day, long period) {
        return body("subjectId", subject, "day", day, "periodId", period);
    }

    private static Map<String, Object> period(Object id, String name, String start, String end) {
        return body("id", id, "type", "PERIOD", "name", name, "startTime", start, "endTime", end);
    }

    private static Map<String, Object> timings(Object... periods) {
        return body("startTime", "08:00", "endTime", "14:00", "periods", List.of(periods));
    }

    // TIMINGS

    @Test
    void theTimingsOfAYearAreSetOnce() {
        Reply read = get(teacher.token(), school.timetable() + "/timings").expect(200);
        assertThat(read.at("/numberOfPeriods").asInt()).isEqualTo(2);
        assertThat(read.at("/periods").size()).isEqualTo(3);
        post(token, school.timetable() + "/timings", TestSchool.timingBody()).error(409, "already set");
        TestSchool other = new TestSchool(this);
        get(other.head.token(), other.timetable() + "/timings").error(404, "not set");
        put(other.head.token(), other.timetable() + "/timings", TestSchool.timingBody()).expect(404);
        get(token, school.timetable() + "/timings?yearId=" + NOWHERE).expect(404);
    }

    @Test
    void wrongTimings() {
        TestSchool other = new TestSchool(this);
        String path = other.timetable() + "/timings";
        String head = other.head.token();
        Map<String, Object> one = period(null, "One", "08:00", "09:00");
        post(head, path, timings()).invalid("periods");
        post(head, path, with(timings(one), "endTime", "07:00")).error(400, "end after");
        post(head, path, timings(period(null, "One", "09:00", "09:00"))).error(400, "end after");
        post(head, path, timings(period(null, "One", "07:00", "09:00"))).error(400, "outside");
        post(head, path, timings(one, period(null, "Two", "08:30", "10:00"))).error(400, "overlap");
        post(head, path, timings(one, period(null, " ONE ", "09:00", "10:00"))).error(400, "twice");
        post(head, path, timings(period(first, "One", "08:00", "09:00"))).error(400, "period ID");
        post(head, path, timings(with(one, "type", "BREAK"))).error(400, "at least one period");
        post(head, path, timings(with(one, "startTime", "25:00"))).expect(400);
        post(head, path, timings(with(one, "name", null))).invalid("periods[0].name");
        assertThat(number("SELECT COUNT(*) FROM timetable_periods WHERE school_id = ?", other.id))
                .isZero();
    }

    private TestSchool schoolWithTimings() {
        TestSchool other = new TestSchool(this);
        post(other.head.token(), other.timetable() + "/timings", timings(
                period(null, "One", "08:00", "09:00"), period(null, "Two", "09:00", "10:00"),
                period(null, "Three", "10:00", "11:00"))).expect(201);
        return other;
    }

    private Map<Long, String> names(TestSchool of) {
        Map<Long, String> names = new HashMap<>();
        get(of.head.token(), of.timetable() + "/timings").expect(200).at("/periods").forEach(
                row -> names.put(row.path("id").asLong(), row.path("name").asString()));
        return names;
    }

    @Test
    void twoPeriodsCanSwapTheirNames() {
        TestSchool other = schoolWithTimings();
        long one = other.period("One");
        long two = other.period("Two");
        long three = other.period("Three");
        put(other.head.token(), other.timetable() + "/timings", timings(
                period(one, "Two", "08:00", "09:00"), period(two, "One", "09:00", "10:00"),
                period(three, "Three", "10:00", "11:00"))).expect(200);
        assertThat(names(other)).containsExactlyInAnyOrderEntriesOf(
                Map.of(one, "Two", two, "One", three, "Three"));
    }

    @Test
    void twoPeriodsCanSwapTheirTimes() {
        TestSchool other = schoolWithTimings();
        long one = other.period("One");
        long two = other.period("Two");
        long three = other.period("Three");
        put(other.head.token(), other.timetable() + "/timings", timings(
                period(two, "Two", "08:00", "09:00"), period(one, "One", "09:00", "10:00"),
                period(three, "Three", "10:00", "11:00"))).expect(200);
        assertThat(names(other)).containsExactlyInAnyOrderEntriesOf(
                Map.of(one, "One", two, "Two", three, "Three"));
        assertThat(get(other.head.token(), other.timetable() + "/timings").at("/periods/0/id")
                .asLong()).isEqualTo(two);
    }

    @Test
    void aNewPeriodAtTheStartMovesTheNamesOfTheOthers() {
        TestSchool other = schoolWithTimings();
        long one = other.period("One");
        long two = other.period("Two");
        long three = other.period("Three");
        put(other.head.token(), other.timetable() + "/timings", timings(
                period(null, "One", "08:00", "08:45"), period(one, "Two", "08:45", "09:30"),
                period(two, "Three", "09:30", "10:15"), period(three, "Four", "10:15", "11:00")))
                .expect(200);
        assertThat(names(other)).hasSize(4).containsEntry(one, "Two").containsEntry(two, "Three")
                .containsEntry(three, "Four");
    }

    @Test
    void removingAPeriodWithLessonsNeedsAConfirmation() {
        TestSchool other = schoolWithTimings();
        long room = other.schoolClass("Class 1", null, null);
        long subject = other.subject(room, "Maths", other.head.id());
        long one = other.period("One");
        long two = other.period("Two");
        post(other.head.token(), other.timetable() + "/classes/" + room + "/slots",
                body("slots", List.of(slot(subject, "MONDAY", one), slot(subject, "MONDAY", two))))
                .expect(201);
        Map<String, Object> shorter = timings(period(one, "One", "08:00", "09:00"));
        String path = other.timetable() + "/timings";
        put(other.head.token(), path, shorter).error(409, "1 lesson");
        assertThat(names(other)).hasSize(3);
        put(other.head.token(), path + "?removeLessons=true", shorter).expect(200);
        assertThat(names(other)).hasSize(1);
        assertThat(number("SELECT COUNT(*) FROM timetable_slots WHERE class_id = ?", room)).isEqualTo(1);
    }

    // LESSONS

    @Test
    void addChangeAndRemoveALesson() {
        long id = school.schoolClass("Lessons " + next(), null, null);
        long subject = school.subject(id, "Art", school.staff().id());
        post(token, slots(id), body("slots", List.of(slot(subject, "MONDAY", first),
                with(slot(subject, "TUESDAY", first), "room", "Lab " + id)))).expect(201);
        Reply week = get(teacher.token(), school.timetable() + "/classes/" + id).expect(200);
        assertThat(week.at("/slots").size()).isEqualTo(2);
        assertThat(week.at("/canEdit").asBoolean()).isFalse();
        long slotId = week.at("/slots/0/id").asLong();
        put(token, slots(id) + "/" + slotId, slot(subject, "FRIDAY", second)).expect(200);
        put(token, slots(id) + "/" + slotId, slot(subject, "TUESDAY", first))
                .error(409, "already has");
        delete(token, slots(id) + "/" + slotId).expect(204);
        delete(token, slots(id) + "/" + slotId).expect(404);
        put(token, slots(id) + "/" + slotId, slot(subject, "FRIDAY", second)).expect(404);
        get(token, school.timetable() + "/classes/" + NOWHERE).expect(404);
    }

    @Test
    void wrongLessonsAreAllRefused() {
        long id = school.schoolClass("Wrong " + next(), null, null);
        long subject = school.subject(id, "Art", school.staff().id());
        long noTeacher = school.subject(id, "Music", null);
        Map<String, Object> good = slot(subject, "MONDAY", first);
        post(token, slots(id), body("slots", List.of(good, slot(subject, "MONDAY", first))))
                .error(409, "already has");
        post(token, slots(id), body("slots", List.of(good,
                slot(subject, "MONDAY", school.period("Lunch"))))).error(400, "break");
        post(token, slots(id), body("slots", List.of(good, slot(subjectId, "FRIDAY", first))))
                .error(400, "not an active subject");
        post(token, slots(id), body("slots", List.of(good, slot(subject, "FRIDAY", NOWHERE))))
                .error(400, "period");
        post(token, slots(id), body("slots", List.of(good, slot(noTeacher, "FRIDAY", first))))
                .error(409, "no teacher");
        post(token, slots(id), body("slots", List.of())).invalid("slots");
        post(token, slots(id), body("slots", List.of(slot(subject, "NODAY", first)))).expect(400);
        assertThat(number("SELECT COUNT(*) FROM timetable_slots WHERE class_id = ?", id)).isZero();
    }

    @Test
    void aTeacherAndARoomCannotBeInTwoPlaces() {
        Person busy = school.staff();
        long one = school.schoolClass("Clash " + next(), null, null);
        long two = school.schoolClass("Clash " + next(), null, null);
        long subjectOne = school.subject(one, "Art", busy.id());
        long subjectTwo = school.subject(two, "Art", busy.id());
        post(token, slots(one), body("slots", List.of(with(slot(subjectOne, "MONDAY", first),
                "room", "Hall " + one)))).expect(201);
        post(token, slots(two), body("slots", List.of(slot(subjectTwo, "MONDAY", first))))
                .error(409, "already teaches");
        long free = school.subject(two, "Music", school.staff().id());
        post(token, slots(two), body("slots", List.of(with(slot(free, "MONDAY", first),
                "room", "hall " + one)))).error(409, "already used");
        post(token, slots(two), body("slots", List.of(slot(free, "MONDAY", first)))).expect(201);
        // Also through the subject
        patch(token, school.academics() + "/subjects/" + free + "/teacher",
                body("teacherId", busy.id())).error(409, "clash");
        assertThat(get(busy.token(), school.timetable() + "/teachers/" + busy.id()).expect(200)
                .at("/slots").size()).isEqualTo(1);
        get(token, school.timetable() + "/teachers/" + NOWHERE).expect(404);
    }

    @Test
    void onlyTheClassTeacherAndTheSuperAdminChangeATimetable() {
        post(school.staff().token(), slots(classId),
                body("slots", List.of(slot(subjectId, "SATURDAY", first)))).error(403, "class teacher");
        post(teacher.token(), slots(classId),
                body("slots", List.of(slot(subjectId, "SATURDAY", first)))).expect(201);
        put(teacher.token(), school.timetable() + "/timings", TestSchool.timingBody()).expect(403);
    }

    @Test
    void twoClassesCannotTakeOneTeacherAtTheSameMoment() throws Exception {
        Person busy = school.staff();
        List<Callable<Reply>> calls = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            long id = school.schoolClass("Race " + next(), null, null);
            long subject = school.subject(id, "Art", busy.id());
            calls.add(() -> post(token, slots(id), body("slots",
                    List.of(slot(subject, "WEDNESDAY", second)))));
        }
        assertThat(together(calls).stream().map(Reply::status).sorted())
                .containsExactly(201, 409, 409);
    }
}
