package com.example.evergreenschool.api.support;

import java.time.LocalDate;
import java.util.List;

import static com.example.evergreenschool.api.support.ApiTest.body;
import static com.example.evergreenschool.api.support.ApiTest.lastWorkingDay;
import static com.example.evergreenschool.api.support.ApiTest.today;

/** A school with at least one record of everything, made through the real APIs. */
public class FullSchool extends TestSchool {

    /** Part of a name in every kind of record, to find data of this school in an answer. */
    public final String mark = "Secret" + number;

    public final Person teacher = staff();
    public final Person employee = staff();
    public final long role = role(mark + " role", api.root(), "LIBRARY");
    public final long classId = schoolClass(mark + " class", "A", teacher.id());
    public final long subjectId = subject(classId, mark + " maths", teacher.id());
    public final long studentId = student(classId, "1");
    public final long guardianId;
    public final long feeTypeId = feeType(mark + " tuition", "YEARLY");
    public final long structureId = structure(classId, mark + " fees", feeTypeId, "1000");
    public final long studentFeeId = assign(structureId, studentId);
    public final long leaveTypeId = leaveType(mark + " leave", "10", false, false);
    public final long leaveId;
    public final long holidayId;
    public final LocalDate holiday = today().plusDays(40);
    public final long eventId;
    public final long periodId;
    public final long slotId;
    public final long examId;
    public final long lockedExamId;

    public FullSchool(ApiTest api) {
        super(api);
        String token = head.token();
        guardianId = api.number("SELECT id FROM student_guardians WHERE student_id = ?", studentId);

        api.post(token, fees() + "/payments", paymentBody(studentId, studentFeeId, "100"))
                .expect(201);

        api.put(token, hrms() + "/settings",
                body("weeklyOffs", List.of("SUNDAY"), "leaveYearStartMonth", 4)).expect(200);
        leaveId = api.post(token, hrms() + "/leaves", leaveBody()).expect(201).id();
        api.put(token, hrms() + "/attendance", attendanceBody(employee.id())).expect(200);
        api.post(token, hrms() + "/holidays", body("holidayName", mark + " holiday",
                "startDate", holiday.toString())).expect(201);
        holidayId = api.number("SELECT MAX(id) FROM holidays WHERE school_id = ?", id);

        eventId = api.post(token, "/api/v1/calendar/school/" + id + "/events", eventBody())
                .expect(201).id();

        api.put(teacher.token(), "/api/v1/attendance/classes/" + classId,
                classAttendanceBody()).expect(200);

        api.post(token, timetable() + "/timings", timingBody()).expect(201);
        periodId = period("Period 1");
        api.post(token, timetable() + "/classes/" + classId + "/slots",
                body("slots", List.of(slotBody("MONDAY")))).expect(201);
        slotId = api.number("SELECT MAX(id) FROM timetable_slots WHERE school_id = ?", id);

        api.put(token, exams() + "/grades", gradesBody()).expect(200);
        examId = openExam(mark + " open exam");
        lockedExamId = openExam(mark + " locked exam");
        api.put(token, exams() + "/" + lockedExamId + "/classes/" + classId + "/subjects/"
                + subjectId + "/marks", marksBody("40")).expect(200);
        api.post(token, exams() + "/" + lockedExamId + "/classes/" + classId + "/lock", null)
                .expect(200);
    }

    private long openExam(String name) {
        long exam = api.post(head.token(), exams(), examBody(name, classId)).expect(201).id();
        api.post(head.token(), exams() + "/" + exam + "/open", null).expect(200);
        api.put(head.token(), exams() + "/" + exam + "/classes/" + classId + "/subjects",
                examSubjectsBody()).expect(200);
        return exam;
    }

    public Object leaveBody() {
        LocalDate day = nextWorkingDay(today().plusDays(10));
        return body("userId", employee.id(), "leaveTypeId", leaveTypeId,
                "startDate", day.toString(), "endDate", day.toString(), "reason", mark);
    }

    public static LocalDate nextWorkingDay(LocalDate day) {
        return day.getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? day.plusDays(1) : day;
    }

    public Object attendanceBody(long userId) {
        return body("date", lastWorkingDay().toString(),
                "entries", List.of(body("userId", userId, "status", "PRESENT")));
    }

    public Object classAttendanceBody() {
        return body("date", lastWorkingDay().toString(),
                "presentStudentIds", List.of(studentId), "absentStudentIds", List.of());
    }

    public Object eventBody() {
        return body("heading", mark + " event", "startDate", today().plusDays(5).toString());
    }

    public Object slotBody(String day) {
        return body("subjectId", subjectId, "day", day, "periodId", periodId);
    }

    public static Object gradesBody() {
        return body("grades", List.of(body("grade", "A", "minPercentage", 60),
                body("grade", "B", "minPercentage", 0)));
    }

    public Object examSubjectsBody() {
        return body("subjects", List.of(body("subjectId", subjectId,
                "theoryMaxMarks", 50, "theoryPassingMarks", 20)));
    }

    public Object marksBody(String theory) {
        return body("marks", List.of(body("studentId", studentId, "theory", theory)));
    }
}
