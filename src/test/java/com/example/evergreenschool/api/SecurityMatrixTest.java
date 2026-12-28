package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.ApiTest;
import com.example.evergreenschool.api.support.EndpointRecorder;
import com.example.evergreenschool.api.support.Endpoints;
import com.example.evergreenschool.api.support.Endpoints.Endpoint;
import com.example.evergreenschool.api.support.FullSchool;
import com.example.evergreenschool.api.support.Reply;
import com.example.evergreenschool.api.support.TestSchool;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may call which API, for every API: without a login, per role, and across schools. */
class SecurityMatrixTest extends ApiTest {

    private static final Set<String> WITHOUT_LOGIN = Set.of(
            "GET /api/auth/csrf", "POST /api/auth/register", "POST /api/auth/login",
            "POST /api/auth/refresh", "POST /api/auth/logout");

    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    private FullSchool school;
    private FullSchool otherSchool;
    private TestSchool schoolWithoutModules;

    @BeforeAll
    void makeSchools() {
        school = new FullSchool(this);
        otherSchool = new FullSchool(this);
        schoolWithoutModules = new TestSchool(this, new String[0]);
    }

    Stream<Endpoint> endpoints() {
        return Endpoints.all(school, school.id).stream();
    }

    @Test
    void everyApiIsInTheList() {
        Set<String> real = new TreeSet<>();
        requestMappingHandlerMapping.getHandlerMethods().forEach((mapping, method) -> {
            if (method.getBeanType().getName().startsWith("com.example.evergreenschool.controller")) {
                mapping.getMethodsCondition().getMethods().forEach(http -> mapping
                        .getPatternValues().forEach(path -> real.add(http + " " + path)));
            }
        });
        Set<String> listed = endpoints().map(Endpoint::name)
                .collect(Collectors.toCollection(TreeSet::new));
        listed.addAll(WITHOUT_LOGIN);

        assertThat(listed).containsExactlyElementsOf(real);
    }

    // AUTHENTICATION

    @ParameterizedTest
    @MethodSource("endpoints")
    void needsALogin(Endpoint endpoint) {
        String signedBySomebodyElse = "eyJhbGciOiJIUzI1NiJ9."
                + "eyJzdWIiOiIxIiwiaXNzIjoiZXZlcmdyZWVuLXNjaG9vbCIsInR5cGUiOiJBQ0NFU1MifQ."
                + "c2lnbmF0dXJlLW9mLXNvbWVib2R5LWVsc2UtMDAwMDA";
        String withoutSignature = "eyJhbGciOiJub25lIn0."
                + "eyJzdWIiOiIxIiwiaXNzIjoiZXZlcmdyZWVuLXNjaG9vbCIsInR5cGUiOiJBQ0NFU1MifQ.";
        for (String token : new String[]{null, "nonsense", signedBySomebodyElse, withoutSignature}) {
            Reply reply = call(token, endpoint.method(), endpoint.path(), endpoint.body());
            EndpointRecorder.record(endpoint.name(), reply.status());
            reply.error(401, "Unauthorized");
        }
    }

    // AUTHORIZATION

    @Test
    void everyRoleReachesOnlyItsOwnApis() {
        Map<String, Person> people = new LinkedHashMap<>();
        people.put("an employee without a role", school.staff());
        for (String module : TestSchool.MODULES) {
            people.put(module, school.staff(module));
        }
        // The fixed role gives its rights without any module
        Person superAdmin = school.staff();
        db.update("INSERT INTO user_role_mapping (user_id, role_id, status, created_by, created_at, "
                + "updated_at) VALUES (?, ?, 'ACTIVE', 1, NOW(6), NOW(6))",
                superAdmin.id(), school.superAdminRole);

        SoftAssertions softly = new SoftAssertions();
        people.forEach((role, person) -> check(softly, role, person.token(), Set.of(role)));
        check(softly, "SUPER_ADMIN with every module", superAdmin.token(),
                union(TestSchool.MODULES, Endpoints.SUPER_ADMIN));
        check(softly, "the IT admin", root(), null);
        softly.assertAll();
    }

    private void check(SoftAssertions softly, String who, String token, Set<String> rights) {
        for (Endpoint endpoint : Endpoints.withoutRecords(school)) {
            // It would end the session that the next calls need
            if (endpoint.path().equals("/api/auth/logout-all")) {
                continue;
            }
            boolean allowed = rights == null ? endpoint.itAdmin()
                    : endpoint.access().stream().anyMatch(right -> right.equals(Endpoints.ANYBODY)
                    || right.startsWith(Endpoints.SCHOOL_HAS) || rights.contains(right));
            Reply reply = call(token, endpoint.method(), endpoint.path(), endpoint.body());
            boolean refused = reply.status() == 403 && (reply.message().equals("Access denied")
                    || reply.message().equals("Only the staff of a school can use this."));
            softly.assertThat(refused).as("%s refused for %s (status %s %s)",
                    endpoint, who, reply.status(), reply.message()).isEqualTo(!allowed);
            softly.assertThat(reply.status()).as("%s for %s", endpoint, who)
                    .isNotIn(401, 405, 500, 503);
        }
    }

    private static Set<String> union(List<String> modules, String other) {
        Set<String> all = new TreeSet<>(modules);
        all.add(other);
        return all;
    }

    // Also the head of a school cannot use a module that the school has not purchased
    @Test
    void aSchoolWithoutModulesReachesNoModule() {
        SoftAssertions softly = new SoftAssertions();
        String own = "/school/" + schoolWithoutModules.id;
        for (Endpoint endpoint : Endpoints.withoutRecords(school)) {
            if (endpoint.access().contains(Endpoints.ANYBODY)
                    || endpoint.pattern().contains("/calendar/")) {
                continue;
            }
            String path = endpoint.path().replace("/school/" + school.id, own)
                    .replace("/school-modules/" + school.id,
                            "/school-modules/" + schoolWithoutModules.id);
            Reply reply = call(schoolWithoutModules.head.token(),
                    endpoint.method(), path, endpoint.body());
            softly.assertThat(reply.status()).as("%s answered %s", endpoint, reply.raw())
                    .isEqualTo(403);
        }
        softly.assertAll();
    }

    // CROSS-SCHOOL ISOLATION

    /** The head of one school, with every module, uses the URL of another school. */
    @Test
    void nobodyReachesAnotherSchoolThroughItsUrl() {
        attack(Endpoints.all(school, school.id).stream()
                .filter(endpoint -> endpoint.foreign()
                        || endpoint.path().contains("/" + school.id)
                        || endpoint.pattern().equals("/api/v1/users"))
                .toList());
    }

    /** The URL has the own school, but every other ID belongs to the other school. */
    @Test
    void nobodyReachesRecordsOfAnotherSchoolThroughTheOwnUrl() {
        attack(Endpoints.all(school, otherSchool.id).stream().filter(Endpoint::foreign).toList());
    }

    private void attack(List<Endpoint> requests) {
        assertThat(requests).hasSizeGreaterThan(60);
        Person attacker = otherSchool.head;
        Map<String, Object> before = fingerprint();
        List<String> leaks = new ArrayList<>();
        for (Endpoint endpoint : requests) {
            Reply reply = call(attacker.token(), endpoint.method(), endpoint.path(), endpoint.body());
            if (reply.raw().contains(school.mark)) {
                leaks.add(endpoint + " shows data of the other school: " + reply.raw());
            }
            // A list that is filtered by an ID of the other school may be empty
            boolean emptyList = reply.status() == 200 && endpoint.method().equals("GET")
                    && reply.at("/totalElements").asInt(-1) == 0;
            if (!emptyList && !Set.of(400, 403, 404, 409).contains(reply.status())) {
                leaks.add(endpoint + " answered " + reply.status() + " " + reply.raw());
            }
        }
        assertThat(leaks).isEmpty();
        assertThat(fingerprint()).as("records of the attacked school").isEqualTo(before);
    }

    /** All rows of the attacked school, table by table. */
    private Map<String, Object> fingerprint() {
        Map<String, Object> rows = new TreeMap<>();
        List<String> tables = db.queryForList("SELECT table_name FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND column_name = 'school_id'", String.class);
        assertThat(tables).hasSizeGreaterThan(25);
        for (String table : tables) {
            rows.put(table, db.queryForList(
                    "SELECT * FROM `" + table + "` WHERE school_id = ?", school.id).toString());
        }
        rows.put("schools", db.queryForList(
                "SELECT * FROM schools WHERE id = ?", school.id).toString());
        rows.put("guardians", db.queryForList("SELECT * FROM student_guardians WHERE student_id = ?",
                school.studentId).toString());
        rows.put("items", db.queryForList("SELECT * FROM fee_structure_items "
                + "WHERE fee_structure_id = ?", school.structureId).toString());
        rows.put("modules", db.queryForList("SELECT * FROM role_module_mapping WHERE role_id = ?",
                school.role).toString());
        rows.put("roles", db.queryForList("SELECT * FROM user_role_mapping WHERE user_id = ?",
                school.employee.id()).toString());
        return rows;
    }

    /** IDs of the other school inside a request for the own school. */
    @Test
    void aRequestCannotMixInRecordsOfAnotherSchool() {
        String token = otherSchool.head.token();
        FullSchool own = otherSchool;

        put(token, "/api/v1/users/" + own.employee.id(), with(
                body("firstName", "A", "lastName", "B", "gender", "FEMALE", "mobile", "0000000001"),
                "reportingManagerId", school.employee.id())).error(400, "active user of this school");
        put(token, "/api/v1/users/" + own.employee.id(), with(
                body("firstName", "A", "lastName", "B", "gender", "FEMALE", "mobile", "0000000001"),
                "roleIds", List.of(school.role))).error(400, "do not belong to this school");
        put(token, "/api/v1/school-roles/" + own.role + "/modules",
                body("schoolModuleMappingIds", school.mappings("FEE_MGMT")))
                .error(400, "unavailable for your school");
        patch(token, own.academics() + "/classes/" + own.classId + "/class-teacher",
                body("teacherId", school.teacher.id())).expect(404);
        patch(token, own.academics() + "/subjects/" + own.subjectId + "/teacher",
                body("teacherId", school.teacher.id())).expect(404);
        put(token, own.students() + "/" + own.studentId, with(own.studentBody(own.classId, "1"),
                "guardians", List.of(body("id", school.guardianId, "guardianName", "Changed",
                        "relationship", "FATHER", "mobile", "0000000009",
                        "isPrimaryContact", true)))).error(400, "do not belong to this student");
        post(token, own.fees() + "/assignments", body(
                "studentIds", List.of(own.studentId, school.studentId),
                "academicYearId", own.yearId, "feeStructureId", own.structureId))
                .error(400, "Nothing was assigned");
        post(token, own.fees() + "/structures", body(
                "classIds", List.of(own.classId), "structureName", "Mixed",
                "fees", List.of(body("feeTypeId", school.feeTypeId, "amount", 1,
                        "dueDate", today().toString())))).expect(404);
        put(token, own.fees() + "/structures/" + own.structureId, body(
                "structureName", "Mixed", "status", "ACTIVE",
                "fees", List.of(body("feeTypeId", school.feeTypeId, "amount", 1,
                        "dueDate", today().toString())))).expect(404);
        post(token, own.fees() + "/payments",
                own.paymentBody(own.studentId, school.studentFeeId, "1")).expect(404);
        post(token, own.exams(), own.examBody("Mixed", own.classId, school.classId)).expect(404);
        put(token, own.exams() + "/" + own.examId + "/classes/" + own.classId + "/subjects/"
                + own.subjectId + "/marks", school.marksBody("1"))
                .error(400, "not in this class");
        post(token, own.timetable() + "/classes/" + own.classId + "/slots",
                body("slots", List.of(school.slotBody("FRIDAY")))).expect(400);

        assertThat(get(token, own.fees() + "/structures").expect(200).raw())
                .doesNotContain("Mixed");
        assertThat(get(token, own.exams()).expect(200).raw()).doesNotContain("Mixed");
    }

    /** The class teacher of one school, for a class of another school. */
    @Test
    void aTeacherOfAnotherSchoolGetsNoAttendanceAndNoMarks() {
        String token = otherSchool.teacher.token();
        get(token, "/api/v1/attendance/classes/" + school.classId + "/students").expect(403);
        put(token, "/api/v1/attendance/classes/" + school.classId, school.classAttendanceBody())
                .expect(403);
        get(token, otherSchool.exams() + "/" + school.examId + "/classes/" + school.classId)
                .expect(403);
    }
}
