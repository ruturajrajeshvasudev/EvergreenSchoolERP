package com.example.evergreenschool.api.support;

import com.example.evergreenschool.api.support.TestSchool.Person;

import java.util.List;
import java.util.Set;

import static com.example.evergreenschool.api.support.ApiTest.body;
import static com.example.evergreenschool.api.support.ApiTest.next;
import static com.example.evergreenschool.api.support.ApiTest.today;
import static com.example.evergreenschool.api.support.ApiTest.with;

/**
 * Every API that needs a login, with a request that is valid for one school, and who may call it.
 * SecurityMatrixTest fails when an API is missing here, so a new API cannot be forgotten.
 */
public final class Endpoints {

    /** Every logged-in user passes the role check. The service may still refuse. */
    public static final String ANYBODY = "ANYBODY";
    public static final String IT_ADMIN = "IT_ADMIN";
    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    /** Every employee, when the school has purchased the module. */
    public static final String SCHOOL_HAS = "SCHOOL_HAS:";

    /**
     * @param path     what is really called
     * @param access   a module key, or one of the constants above. The IT admin always may,
     *                 except where the API is only for the staff of a school.
     * @param foreign  false when the request has no ID that belongs to a school
     */
    public record Endpoint(
            String method, String pattern, String path, Object body,
            Set<String> access, boolean itAdmin, boolean foreign) {

        public String name() {
            return method + " " + pattern;
        }

        @Override
        public String toString() {
            return name();
        }
    }

    private Endpoints() {
    }

    /** All IDs are those of this school, but the school in the URL can be another one. */
    public static List<Endpoint> all(FullSchool s, long schoolInUrl) {
        return build(new Ids(s.classId, s.subjectId, s.studentId, s.feeTypeId, s.structureId,
                s.studentFeeId, s.leaveTypeId, s.leaveId, s.holidayId, s.eventId, s.slotId,
                s.examId, s.lockedExamId, s.role, s.employee, s.teacher), s, schoolInUrl);
    }

    /** The same requests for records that do not exist, so that nothing is changed. */
    public static List<Endpoint> withoutRecords(FullSchool s) {
        long no = ApiTest.NOWHERE;
        Person nobody = new Person(no, "nobody", null);
        return build(new Ids(no, no, no, no, no, no, no, no, no, no, no, no, no, no,
                nobody, nobody), s, s.id);
    }

    private record Ids(
            long classId, long subjectId, long studentId, long feeTypeId, long structureId,
            long studentFeeId, long leaveTypeId, long leaveId, long holidayId, long eventId,
            long slotId, long examId, long lockedExamId, long roleId,
            Person employee, Person teacher) {
    }

    private static Endpoint of(
            String method, String pattern, String path, Object body, String... access) {
        return new Endpoint(method, pattern, path, body, Set.of(access), true, true);
    }

    private static Endpoint staffOnly(Endpoint e) {
        return new Endpoint(e.method, e.pattern, e.path, e.body, e.access, false, e.foreign);
    }

    private static Endpoint withoutIds(Endpoint e) {
        return new Endpoint(e.method, e.pattern, e.path, e.body, e.access, e.itAdmin, false);
    }

    private static List<Endpoint> build(Ids i, FullSchool s, long school) {
        String users = "/api/v1/users";
        String roles = "/api/v1/school-roles";
        String ac = "/api/v1/academics/school/";
        String st = "/api/v1/students/school/";
        String fe = "/api/v1/fees/school/";
        String hr = "/api/v1/hrms";
        String tt = "/api/v1/timetable/school/";
        String ex = "/api/v1/exams/school/";
        String ca = "/api/v1/calendar/school/";
        String sid = "{schoolId}";

        var user = with(s.personBody("intruder" + next()), "schoolId", school);
        var update = body("firstName", "Changed", "lastName", "Changed", "gender", "FEMALE",
                "mobile", "0000000009");
        var classUpdate = body("className", "Changed", "sectionName", "Z", "displayOrder", 1,
                "sectionCapacity", 10, "status", "ACTIVE");
        var subjectUpdate = body("subjectName", "Changed", "subjectCode", "CH", "status", "ACTIVE");
        var student = s.studentBody(i.classId, null);
        var studentUpdate = with(student, "guardians", null, "academicMapping", null);
        var fee = List.of(body("feeTypeId", i.feeTypeId, "amount", 5,
                "dueDate", today().toString()));
        var leaveType = body("typeName", "Changed" + next(), "needsHrApproval", false,
                "longLeave", false, "paid", true);
        var event = body("heading", "Changed" + next(), "startDate", today().toString());
        var slot = body("subjectId", i.subjectId, "day", "TUESDAY", "periodId", s.periodId);
        var attendance = s.attendanceBody(i.employee.id());
        var leave = with(asMap(s.leaveBody()), "userId", i.employee.id(),
                "leaveTypeId", i.leaveTypeId, "startDate", day(20), "endDate", day(20));
        var exam = s.examBody("Changed" + next(), i.classId);
        var teacher = body("teacherId", i.teacher.id());
        String examClass = ex + school + "/" + i.examId + "/classes/" + i.classId;
        String examClassPattern = ex + sid + "/{examId}/classes/{classId}";
        String hrmsSchool = SCHOOL_HAS + "HRMS";
        String timetable = SCHOOL_HAS + "TIMETABLE_MGMT";
        String examination = SCHOOL_HAS + "EXAMINATION";

        return List.of(
                // Session
                withoutIds(of("GET", "/api/auth/me", "/api/auth/me", null, ANYBODY)),
                withoutIds(of("POST", "/api/auth/logout-all", "/api/auth/logout-all", null, ANYBODY)),

                // Schools, modules and roles
                withoutIds(of("POST", "/api/v1/schools", "/api/v1/schools",
                        TestSchool.schoolBody(next()), IT_ADMIN)),
                withoutIds(of("GET", "/api/v1/schools", "/api/v1/schools", null, IT_ADMIN)),
                of("GET", "/api/v1/schools/{id}", "/api/v1/schools/" + s.id, null, ANYBODY),
                of("PUT", "/api/v1/schools/{id}", "/api/v1/schools/" + s.id,
                        TestSchool.schoolBody(s.number), IT_ADMIN),
                of("DELETE", "/api/v1/schools/{id}", "/api/v1/schools/"
                        + (i.classId == ApiTest.NOWHERE ? ApiTest.NOWHERE : s.id), null, IT_ADMIN),
                withoutIds(of("GET", "/api/v1/modules", "/api/v1/modules", null, IT_ADMIN)),
                withoutIds(of("GET", "/api/v1/school-modules/{schoolId}",
                        "/api/v1/school-modules/" + school, null, "ROLE_MANAGEMENT")),
                // The IT admin really changes this, so without records there is no school either
                of("PUT", "/api/v1/school-modules/{schoolId}", "/api/v1/school-modules/"
                                + (i.classId == ApiTest.NOWHERE ? ApiTest.NOWHERE : school),
                        body("moduleIds", List.of()), IT_ADMIN),
                withoutIds(of("POST", roles + "/school/{schoolId}", roles + "/school/" + school,
                        body("roleName", "Changed" + next()), "ROLE_MANAGEMENT")),
                withoutIds(of("GET", roles + "/school/{schoolId}", roles + "/school/" + school,
                        null, "ROLE_MANAGEMENT")),
                of("GET", roles + "/school/{schoolId}/{roleId}",
                        roles + "/school/" + school + "/" + i.roleId, null, "ROLE_MANAGEMENT"),
                of("PUT", roles + "/school/{schoolId}/{roleId}",
                        roles + "/school/" + school + "/" + i.roleId,
                        body("roleName", "Changed", "status", "ACTIVE"), "ROLE_MANAGEMENT"),
                of("GET", roles + "/{roleId}/modules", roles + "/" + i.roleId + "/modules",
                        null, "ROLE_MANAGEMENT"),
                of("PUT", roles + "/{roleId}/modules", roles + "/" + i.roleId + "/modules",
                        body("schoolModuleMappingIds", List.of()), "ROLE_MANAGEMENT"),

                // Users
                withoutIds(of("POST", users, users, user, "USER_MANAGEMENT")),
                withoutIds(of("GET", users + "/me", users + "/me", null, ANYBODY)),
                of("GET", users + "/{id}", users + "/" + i.employee.id(), null,
                        "USER_MANAGEMENT", "HRMS"),
                withoutIds(of("GET", users + "/school/{schoolId}", users + "/school/" + school,
                        null, "USER_MANAGEMENT", "HRMS")),
                of("PUT", users + "/{id}", users + "/" + i.employee.id(), update, "USER_MANAGEMENT"),
                withoutIds(of("PUT", users + "/me/password", users + "/me/password",
                        body("currentPassword", "wrong", "newPassword", "Another@12345"), ANYBODY)),
                of("PUT", users + "/{id}/password", users + "/" + i.employee.id() + "/password",
                        body("newPassword", "Another@12345"), "USER_MANAGEMENT"),
                of("PATCH", users + "/{id}/block", users + "/" + i.employee.id() + "/block",
                        null, "USER_MANAGEMENT"),
                of("PATCH", users + "/{id}/unblock", users + "/" + i.employee.id() + "/unblock",
                        null, "USER_MANAGEMENT"),
                of("DELETE", users + "/{id}", users + "/" + i.employee.id(), null,
                        "USER_MANAGEMENT"),

                // Academics
                withoutIds(of("GET", ac + sid + "/years", ac + school + "/years", null,
                        "ACADEMIC_MGMT")),
                of("GET", ac + sid + "/summary", ac + school + "/summary?yearId=" + s.yearId, null,
                        "ACADEMIC_MGMT"),
                of("GET", ac + sid + "/options", ac + school + "/options?yearId=" + s.yearId, null,
                        "ACADEMIC_MGMT", "STUDENT_MGMT", "ATTENDANCE", "FEE_MGMT"),
                of("GET", ac + sid + "/classes", ac + school + "/classes?yearId=" + s.yearId, null,
                        "ACADEMIC_MGMT"),
                of("POST", ac + sid + "/classes", ac + school + "/classes",
                        s.classBody("Changed" + next(), null, null), "ACADEMIC_MGMT"),
                of("PUT", ac + sid + "/classes/{classId}", ac + school + "/classes/" + i.classId,
                        classUpdate, "ACADEMIC_MGMT"),
                of("PATCH", ac + sid + "/classes/{classId}/class-teacher",
                        ac + school + "/classes/" + i.classId + "/class-teacher", teacher,
                        "ACADEMIC_MGMT"),
                of("GET", ac + sid + "/subjects", ac + school + "/subjects?yearId=" + s.yearId,
                        null, "ACADEMIC_MGMT"),
                withoutIds(of("GET", ac + sid + "/subjects/mine", ac + school + "/subjects/mine",
                        null, ANYBODY)),
                withoutIds(of("GET", ac + sid + "/subjects/teachers",
                        ac + school + "/subjects/teachers", null, "ACADEMIC_MGMT")),
                of("GET", ac + sid + "/subjects/teachers/{teacherId}",
                        ac + school + "/subjects/teachers/" + i.teacher.id(), null, "ACADEMIC_MGMT"),
                of("POST", ac + sid + "/subjects", ac + school + "/subjects",
                        body("classIds", List.of(i.classId), "subjectName", "Changed",
                                "subjectCode", "C" + next()), "ACADEMIC_MGMT"),
                of("PUT", ac + sid + "/subjects/{subjectId}",
                        ac + school + "/subjects/" + i.subjectId, subjectUpdate, "ACADEMIC_MGMT"),
                of("PATCH", ac + sid + "/subjects/{subjectId}/teacher",
                        ac + school + "/subjects/" + i.subjectId + "/teacher", teacher,
                        "ACADEMIC_MGMT"),

                // Students
                of("POST", st + sid, st + school, student, "STUDENT_MGMT"),
                of("GET", st + sid, st + school + "?classId=" + i.classId, null, "STUDENT_MGMT"),
                of("GET", st + sid + "/{studentId}", st + school + "/" + i.studentId, null,
                        "STUDENT_MGMT"),
                of("PUT", st + sid + "/{studentId}", st + school + "/" + i.studentId,
                        studentUpdate, "STUDENT_MGMT"),
                of("PATCH", st + sid + "/{studentId}/status",
                        st + school + "/" + i.studentId + "/status", body("status", "TRANSFERRED"),
                        "STUDENT_MGMT"),

                // Attendance of a class: the class teacher, without any role
                staffOnly(of("GET", "/api/v1/attendance/classes/{classId}/students",
                        "/api/v1/attendance/classes/" + i.classId + "/students", null, ANYBODY)),
                staffOnly(of("PUT", "/api/v1/attendance/classes/{classId}",
                        "/api/v1/attendance/classes/" + i.classId, s.classAttendanceBody(),
                        ANYBODY)),

                // Fees
                withoutIds(of("GET", fe + sid + "/types", fe + school + "/types", null, "FEE_MGMT")),
                withoutIds(of("POST", fe + sid + "/types", fe + school + "/types",
                        body("feeName", "Changed" + next(), "chargeFrequency", "YEARLY"),
                        "FEE_MGMT")),
                of("PUT", fe + sid + "/types/{typeId}", fe + school + "/types/" + i.feeTypeId,
                        body("feeName", "Changed", "chargeFrequency", "YEARLY",
                                "status", "ACTIVE"), "FEE_MGMT"),
                of("GET", fe + sid + "/structures", fe + school + "/structures?yearId=" + s.yearId,
                        null, "FEE_MGMT"),
                of("POST", fe + sid + "/structures", fe + school + "/structures",
                        body("classIds", List.of(i.classId), "structureName", "Changed" + next(),
                                "fees", fee), "FEE_MGMT"),
                of("PUT", fe + sid + "/structures/{structureId}",
                        fe + school + "/structures/" + i.structureId,
                        body("structureName", "Changed", "status", "ACTIVE", "fees", fee,
                                "updateUnpaid", true), "FEE_MGMT"),
                of("GET", fe + sid + "/structures/{structureId}/students",
                        fe + school + "/structures/" + i.structureId + "/students", null,
                        "FEE_MGMT"),
                of("POST", fe + sid + "/assignments", fe + school + "/assignments",
                        body("studentIds", List.of(i.studentId), "academicYearId", s.yearId,
                                "feeStructureId", i.structureId), "FEE_MGMT"),
                of("GET", fe + sid + "/students", fe + school + "/students?classId=" + i.classId,
                        null, "FEE_MGMT"),
                of("GET", fe + sid + "/students/{studentId}",
                        fe + school + "/students/" + i.studentId, null, "FEE_MGMT"),
                of("PUT", fe + sid + "/student-fees/{studentFeeId}",
                        fe + school + "/student-fees/" + i.studentFeeId,
                        body("amount", 500, "dueDate", today().toString(), "status", "ACTIVE",
                                "note", "Changed"), "FEE_MGMT"),
                of("POST", fe + sid + "/payments", fe + school + "/payments",
                        s.paymentBody(i.studentId, i.studentFeeId, "1"), "FEE_MGMT"),
                of("GET", fe + sid + "/payments", fe + school + "/payments?studentId=" + i.studentId,
                        null, "FEE_MGMT"),

                // HRMS
                withoutIds(of("GET", hr + "/school/{schoolId}/settings",
                        hr + "/school/" + school + "/settings", null, "HRMS")),
                withoutIds(of("PUT", hr + "/school/{schoolId}/settings",
                        hr + "/school/" + school + "/settings",
                        body("weeklyOffs", List.of("SUNDAY"), "leaveYearStartMonth", 4), "HRMS")),
                withoutIds(of("GET", hr + "/school/{schoolId}/leave-types",
                        hr + "/school/" + school + "/leave-types", null, "HRMS")),
                withoutIds(of("POST", hr + "/school/{schoolId}/leave-types",
                        hr + "/school/" + school + "/leave-types", leaveType, "HRMS")),
                of("PUT", hr + "/school/{schoolId}/leave-types/{typeId}",
                        hr + "/school/" + school + "/leave-types/" + i.leaveTypeId,
                        with(leaveType, "status", "INACTIVE"), "HRMS"),
                withoutIds(of("GET", hr + "/school/{schoolId}/holidays",
                        hr + "/school/" + school + "/holidays", null, hrmsSchool)),
                withoutIds(of("POST", hr + "/school/{schoolId}/holidays",
                        hr + "/school/" + school + "/holidays",
                        body("holidayName", "Changed", "startDate", day(300)), "HRMS")),
                of("DELETE", hr + "/school/{schoolId}/holidays/{holidayId}",
                        hr + "/school/" + school + "/holidays/" + i.holidayId, null, "HRMS"),
                withoutIds(staffOnly(of("GET", hr + "/me/leave-balance", hr + "/me/leave-balance",
                        null, hrmsSchool))),
                withoutIds(staffOnly(of("GET", hr + "/me/leaves", hr + "/me/leaves", null,
                        hrmsSchool))),
                staffOnly(of("POST", hr + "/me/leaves", hr + "/me/leaves", leave, hrmsSchool)),
                withoutIds(staffOnly(of("GET", hr + "/approvals", hr + "/approvals", null,
                        hrmsSchool))),
                of("PATCH", hr + "/leaves/{leaveId}/decision",
                        hr + "/leaves/" + i.leaveId + "/decision", body("decision", "APPROVED"),
                        hrmsSchool),
                of("PATCH", hr + "/leaves/{leaveId}/cancel",
                        hr + "/leaves/" + i.leaveId + "/cancel", null, hrmsSchool),
                of("GET", hr + "/school/{schoolId}/leaves",
                        hr + "/school/" + school + "/leaves?userId=" + i.employee.id(), null,
                        "HRMS"),
                of("POST", hr + "/school/{schoolId}/leaves", hr + "/school/" + school + "/leaves",
                        leave, "HRMS"),
                withoutIds(of("GET", hr + "/school/{schoolId}/leave-balances",
                        hr + "/school/" + school + "/leave-balances", null, "HRMS")),
                withoutIds(staffOnly(of("GET", hr + "/me/attendance", hr + "/me/attendance", null,
                        hrmsSchool))),
                withoutIds(of("GET", hr + "/school/{schoolId}/attendance",
                        hr + "/school/" + school + "/attendance", null, "HRMS")),
                of("PUT", hr + "/school/{schoolId}/attendance",
                        hr + "/school/" + school + "/attendance", attendance, "HRMS"),
                withoutIds(of("GET", hr + "/school/{schoolId}/attendance/report",
                        hr + "/school/" + school + "/attendance/report", null, "HRMS")),

                // Calendar
                withoutIds(of("GET", ca + sid, ca + school, null, ANYBODY)),
                withoutIds(of("GET", ca + sid + "/upcoming", ca + school + "/upcoming", null,
                        ANYBODY)),
                withoutIds(of("POST", ca + sid + "/events", ca + school + "/events", event,
                        SUPER_ADMIN)),
                of("PUT", ca + sid + "/events/{eventId}", ca + school + "/events/" + i.eventId,
                        event, SUPER_ADMIN),
                of("DELETE", ca + sid + "/events/{eventId}", ca + school + "/events/" + i.eventId,
                        null, SUPER_ADMIN),

                // Timetable
                of("GET", tt + sid + "/timings", tt + school + "/timings?yearId=" + s.yearId, null,
                        timetable),
                of("POST", tt + sid + "/timings", tt + school + "/timings?yearId=" + s.yearId,
                        TestSchool.timingBody(), SUPER_ADMIN),
                of("PUT", tt + sid + "/timings", tt + school + "/timings?yearId="
                                + (i.classId == ApiTest.NOWHERE ? i.classId : s.yearId),
                        TestSchool.timingBody(), SUPER_ADMIN),
                of("GET", tt + sid + "/classes/{classId}", tt + school + "/classes/" + i.classId,
                        null, timetable),
                of("GET", tt + sid + "/teachers/{teacherId}",
                        tt + school + "/teachers/" + i.teacher.id(), null, timetable),
                of("POST", tt + sid + "/classes/{classId}/slots",
                        tt + school + "/classes/" + i.classId + "/slots",
                        body("slots", List.of(slot)), timetable),
                of("PUT", tt + sid + "/classes/{classId}/slots/{slotId}",
                        tt + school + "/classes/" + i.classId + "/slots/" + i.slotId, slot,
                        timetable),
                of("DELETE", tt + sid + "/classes/{classId}/slots/{slotId}",
                        tt + school + "/classes/" + i.classId + "/slots/" + i.slotId, null,
                        timetable),

                // Exams
                of("GET", ex + sid, ex + school + "?yearId=" + s.yearId, null, examination),
                of("POST", ex + sid, ex + school, exam, SUPER_ADMIN),
                of("GET", ex + sid + "/{examId}", ex + school + "/" + i.examId, null, SUPER_ADMIN),
                of("PUT", ex + sid + "/{examId}", ex + school + "/" + i.examId, exam, SUPER_ADMIN),
                of("DELETE", ex + sid + "/{examId}", ex + school + "/" + i.examId, null,
                        SUPER_ADMIN),
                of("POST", ex + sid + "/{examId}/open", ex + school + "/" + i.examId + "/open",
                        null, SUPER_ADMIN),
                of("POST", ex + sid + "/{examId}/classes/{classId}/reopen",
                        ex + school + "/" + i.lockedExamId + "/classes/" + i.classId + "/reopen",
                        null, SUPER_ADMIN),
                of("GET", ex + sid + "/grades", ex + school + "/grades?yearId=" + s.yearId, null,
                        examination),
                of("PUT", ex + sid + "/grades", ex + school + "/grades?changeLockedResults=true"
                                + "&yearId=" + (i.classId == ApiTest.NOWHERE ? i.classId : s.yearId),
                        body("grades", List.of(body("grade", "Z", "minPercentage", 0))),
                        SUPER_ADMIN),
                of("GET", examClassPattern, examClass, null, examination),
                of("PUT", examClassPattern + "/subjects", examClass + "/subjects?removeMarks=true",
                        s.examSubjectsBody(), examination),
                of("GET", examClassPattern + "/subjects/{subjectId}/marks",
                        examClass + "/subjects/" + i.subjectId + "/marks", null, examination),
                of("PUT", examClassPattern + "/subjects/{subjectId}/marks",
                        examClass + "/subjects/" + i.subjectId + "/marks", s.marksBody("1"),
                        examination),
                of("POST", examClassPattern + "/lock", examClass + "/lock", null, examination),
                of("GET", examClassPattern + "/results", ex + school + "/" + i.lockedExamId
                        + "/classes/" + i.classId + "/results", null, examination),
                of("GET", ex + sid + "/{examId}/students/{studentId}/report-card",
                        ex + school + "/" + i.lockedExamId + "/students/" + i.studentId
                                + "/report-card", null, examination)
        );
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, Object> asMap(Object body) {
        return (java.util.Map<String, Object>) body;
    }

    private static String day(int days) {
        return FullSchool.nextWorkingDay(today().plusDays(days)).toString();
    }
}
