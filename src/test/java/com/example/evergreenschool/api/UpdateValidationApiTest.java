package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/** An update needs the same valid values as a create, and a refused one changes nothing. */
class UpdateValidationApiTest extends ApiTest {

    private FullSchool school;
    private String token;

    @BeforeAll
    void makeSchool() {
        school = new FullSchool(this);
        token = school.head.token();
    }

    @Test
    void aSchool() {
        String path = "/api/v1/schools/" + school.id;
        Map<String, Object> valid = TestSchool.schoolBody(school.number);
        String before = get(root(), path).raw();
        put(root(), path, with(valid, "schoolName", " ")).invalid("schoolName");
        put(root(), path, with(valid, "email", "x")).invalid("email");
        put(root(), path, with(valid, "status", null)).invalid("status");
        put(root(), path, with(valid, "activationEndDate", "2000-01-01")).invalid("validDateRange");
        assertThat(get(root(), path).raw()).isEqualTo(before);
    }

    @Test
    void anEvent() {
        String path = "/api/v1/calendar/school/" + school.id + "/events/" + school.eventId;
        put(token, path, body("heading", "", "startDate", today().toString())).invalid("heading");
        put(token, path, body("heading", "X", "startDate", null)).invalid("startDate");
        put(token, path, body("heading", "X", "startDate", today().toString(),
                "endDate", today().minusDays(1).toString())).invalid("validPeriod");
        String other = "Other " + next();
        post(token, "/api/v1/calendar/school/" + school.id + "/events",
                body("heading", other, "startDate", today().toString())).expect(201);
        put(token, path, body("heading", other, "startDate", today().toString()))
                .error(409, "already has");
    }

    @Test
    void anExam() {
        String path = school.exams() + "/" + school.examId;
        Map<String, Object> valid = school.examBody("Update " + next(), school.classId);
        put(token, path, with(valid, "examName", " ")).invalid("examName");
        put(token, path, with(valid, "endDate", today().plusDays(200).toString()))
                .error(400, "end date");
        put(token, path, with(valid, "classIds", List.of())).invalid("classIds");
        put(token, path, with(valid, "classIds", List.of(school.classId, NOWHERE))).expect(404);
        put(token, path, with(valid, "examName", school.mark + " LOCKED exam"))
                .error(409, "already exists");
        // A class with marks cannot be taken out
        long other = school.schoolClass("Other " + next(), null, null);
        put(token, school.exams() + "/" + school.lockedExamId, with(valid, "classIds", List.of(other)))
                .error(409, "Marks are already saved");
        put(token, path, with(valid, "classIds", List.of(other))).expect(200);
        put(token, path, with(valid, "classIds", List.of(school.classId))).expect(200);
    }

    @Test
    void aFeeType() {
        String path = school.fees() + "/types/" + school.feeTypeId;
        Map<String, Object> valid = body("feeName", "X", "chargeFrequency", "YEARLY",
                "status", "ACTIVE");
        put(token, path, with(valid, "feeName", " ")).invalid("feeName");
        put(token, path, with(valid, "chargeFrequency", null)).invalid("chargeFrequency");
        put(token, path, with(valid, "status", null)).invalid("status");
        String other = "Other " + next();
        school.feeType(other, "YEARLY");
        put(token, path, with(valid, "feeName", other)).error(409, "already has");
    }

    @Test
    void aLeaveType() {
        String path = school.hrms() + "/leave-types/" + school.leaveTypeId;
        Map<String, Object> valid = body("typeName", "X", "needsHrApproval", false,
                "longLeave", false, "paid", true, "status", "ACTIVE");
        put(token, path, with(valid, "typeName", " ")).invalid("typeName");
        put(token, path, with(valid, "daysPerYear", -1)).invalid("daysPerYear");
        put(token, path, with(valid, "status", null)).invalid("status");
        String other = "Other " + next();
        school.leaveType(other, "1", false, false);
        put(token, path, with(valid, "typeName", other)).error(409, "already has");
    }

    @Test
    void timingsAndALesson() {
        String timings = school.timetable() + "/timings";
        String before = get(token, timings).raw();
        put(token, timings, with(TestSchool.timingBody(), "startTime", null)).invalid("startTime");
        put(token, timings, with(TestSchool.timingBody(), "endTime", "07:00")).error(400, "end after");
        assertThat(get(token, timings).raw()).isEqualTo(before);

        String lesson = school.timetable() + "/classes/" + school.classId + "/slots/" + school.slotId;
        put(token, lesson, body("subjectId", school.subjectId, "day", "MONDAY")).invalid("periodId");
        put(token, lesson, body("subjectId", NOWHERE, "day", "MONDAY", "periodId", school.periodId))
                .expect(400);
        put(token, lesson, body("subjectId", school.subjectId, "day", "MONDAY",
                "periodId", school.period("Lunch"))).error(400, "break");
        patch(token, school.academics() + "/subjects/" + school.subjectId + "/teacher", body())
                .invalid("teacherId");
    }
}
