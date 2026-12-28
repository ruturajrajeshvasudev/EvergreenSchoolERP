package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/** Requests that no module expects. Never a 500, and always a message and no internals. */
class ErrorHandlingApiTest extends ApiTest {

    private TestSchool school;
    private String token;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
    }

    private void clean(Reply reply) {
        assertThat(reply.message()).as(reply.raw()).isNotBlank();
        assertThat(reply.raw()).doesNotContain("Exception", "SELECT", "org.springframework",
                "com.example", "\tat ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "null", "\"text\"", "{\"slots\":", "{'a':1}", "\u0000"})
    void aBodyThatIsNotARequest(String text) {
        for (String path : List.of("/api/v1/users", school.students(), school.fees() + "/payments",
                school.exams(), school.timetable() + "/timings", school.hrms() + "/leaves")) {
            Reply reply = call(token, "POST", path, text).expect(400);
            clean(reply);
        }
    }

    @Test
    void wrongPathMethodAndType() {
        clean(get(token, "/api/v1/nothing").expect(404));
        clean(delete(token, "/api/v1/modules").expect(405));
        clean(call(token, "POST", school.students(), "<a/>", "Content-Type", "application/xml")
                .expect(415));
        get(null, "/api/v1/nothing").expect(401);
        get(null, "/actuator/env").expect(401);
        get(null, "/v3/api-docs").expect(401);
    }

    @Test
    void anAnswerInAnotherFormatIsNotAServerError() {
        call(token, "GET", "/api/v1/users/me", null, "Accept", "application/xml").expect(406);
        call(token, "GET", school.students() + "/" + NOWHERE, null, "Accept", "application/xml")
                .expect(404, 406);
    }

    @Test
    void tooLargeBodies() {
        clean(post(token, school.students(), with(school.studentBody(1, null),
                "address", "x".repeat(300_000))).expect(400, 413));
        StringBuilder ids = new StringBuilder("1");
        while (ids.length() < 2_100_000) {
            ids.append(",1");
        }
        clean(call(token, "POST", school.fees() + "/assignments",
                "{\"academicYearId\":1,\"feeStructureId\":1,\"studentIds\":[" + ids + "]}")
                .expect(400, 413));
    }

    @Test
    void wrongKindsOfValues() {
        Map<String, Object> student = school.studentBody(1, null);
        for (Object date : List.of("31-12-2020", "2020-13-01", "tomorrow", 5, List.of(1), Map.of())) {
            clean(post(token, school.students(), with(student, "dateOfBirth", date)).expect(400));
        }
        clean(post(token, school.students(), with(student, "guardians", "none")).expect(400));
        clean(post(token, school.students(), with(student, "academicMapping",
                body("academicYearId", "x", "classId", 1))).expect(400));
        clean(post(token, school.students(), with(student, "academicMapping",
                body("academicYearId", new java.math.BigInteger("99999999999999999999"),
                        "classId", 1))).expect(400));
        // Unknown fields are ignored, as before
        long classId = school.schoolClass("Unknown " + next(), null, null);
        post(token, school.students(), with(school.studentBody(classId, null), "id", 5,
                "schoolId", NOWHERE, "status", "PASSED_OUT")).expect(201);
        assertThat(number("SELECT COUNT(*) FROM students WHERE school_id = ? "
                + "AND status = 'PASSED_OUT'", school.id)).isZero();
    }

    /** 7 was read as the 7th day after 1970-01-01, and saved as the due date of a fee. */
    @Test
    void aNumberIsNotADate() {
        long classId = school.schoolClass("Date " + next(), null, null);
        long student = school.student(classId, null);
        long fee = school.assign(school.structure(classId, "S" + next(),
                school.feeType("T" + next(), "YEARLY"), "100"), student);
        clean(put(token, school.fees() + "/student-fees/" + fee,
                body("amount", 100, "dueDate", 7, "status", "ACTIVE")).error(400, "dueDate"));
        assertThat(number("SELECT COUNT(*) FROM student_fees WHERE id = ? AND due_date = ?",
                fee, today())).isEqualTo(1);
    }

    /** 0 was read as the first allowed value, so a payment became CASH. */
    @Test
    void aNumberIsNotAFixedValue() {
        for (Object wrong : List.of(0, "0", 1)) {
            clean(post(token, school.fees() + "/payments", with(school.paymentBody(1, 1, "1"),
                    "paymentMode", wrong)).error(400, "paymentMode"));
            clean(post(token, school.students(), with(school.studentBody(1, null),
                    "gender", wrong)).error(400, "gender"));
        }
    }

    /** 1.9 was cut to 1, so the money went to another fee than the one that was sent. */
    @Test
    void anIdWithDecimalsIsNotCut() {
        long classId = school.schoolClass("Cut " + next(), null, null);
        long student = school.student(classId, null);
        long fee = school.assign(school.structure(classId, "S" + next(),
                school.feeType("T" + next(), "YEARLY"), "100"), student);
        clean(post(token, school.fees() + "/payments", with(school.paymentBody(student, fee, "1"),
                "items", List.of(body("studentFeeId", fee + 0.9, "amount", 1)))).expect(400));
        assertThat(number("SELECT paid_amount FROM student_fees WHERE id = ?", fee)).isZero();
        // Whole numbers still work, also as text
        post(token, school.fees() + "/payments", with(school.paymentBody(student, fee, "1"),
                "items", List.of(body("studentFeeId", "" + fee, "amount", 1)))).expect(201);
    }

    /** It answered 500, and filled the table for the errors of the backend. */
    @Test
    void aBrokenUrlIsNotAServerError() {
        clean(get(token, school.students() + "?search=%ff").expect(400));
        clean(get(token, "/api/v1/calendar/school/" + school.id + "?from=%c3%28").expect(400));
    }

    /** Text goes into JSON for MySQL in many places, so every character must survive. */
    @ParameterizedTest
    @ValueSource(strings = {"O'Brien", "Quote \" and \\ slash", "अनिल 😀", "<script>alert(1)</script>",
            "%_!", "a;DROP TABLE users;--", "{\"a\":[1]}"})
    void everyCharacterIsSavedAsItIs(String text) {
        long classId = school.schoolClass("Text " + next(), null, null);
        Map<String, Object> request = school.studentBody(classId, null);
        request.put("firstName", text);
        request.put("guardians", List.of(body("guardianName", text, "relationship", "FATHER",
                "mobile", "0000000002", "isPrimaryContact", true)));
        long id = post(token, school.students(), request).expect(201).id();
        Reply read = get(token, school.students() + "/" + id).expect(200);
        assertThat(read.at("/firstName").asString()).isEqualTo(text);
        assertThat(read.at("/guardians/0/guardianName").asString()).isEqualTo(text);
        String name = text + " " + next();
        post(token, school.fees() + "/types", body("feeName", name, "chargeFrequency", "YEARLY"))
                .expect(201);
        get(token, school.fees() + "/types").find("feeName", name);
    }

    @Test
    void otherWebsitesCannotUseTheApi() {
        HttpResponseHeaders headers = preflight("https://evil.example.com");
        assertThat(headers.allowed).isNull();
        assertThat(headers.status).isEqualTo(403);
        assertThat(preflight("http://localhost:5173").allowed).isEqualTo("http://localhost:5173");
    }

    private record HttpResponseHeaders(int status, String allowed) {
    }

    // java.net.http does not let anybody set "Origin", so this one uses a plain socket
    private HttpResponseHeaders preflight(String origin) {
        try (java.net.Socket socket = new java.net.Socket("localhost", port)) {
            socket.getOutputStream().write(("OPTIONS /api/v1/users/me HTTP/1.1\r\nHost: localhost\r\n"
                    + "Origin: " + origin + "\r\nAccess-Control-Request-Method: GET\r\n"
                    + "Connection: close\r\n\r\n").getBytes());
            String text = new String(socket.getInputStream().readAllBytes());
            String allowed = text.lines()
                    .filter(line -> line.toLowerCase().startsWith("access-control-allow-origin:"))
                    .map(line -> line.substring(line.indexOf(':') + 1).strip())
                    .findFirst().orElse(null);
            return new HttpResponseHeaders(Integer.parseInt(text.split(" ")[1]), allowed);
        } catch (java.io.IOException ex) {
            throw new AssertionError(ex);
        }
    }
}
