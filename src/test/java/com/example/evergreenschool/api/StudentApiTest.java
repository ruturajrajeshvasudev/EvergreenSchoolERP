package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class StudentApiTest extends ApiTest {

    private TestSchool school;
    private String token;
    private long classId;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        classId = school.schoolClass("Class 5", "A", null);
    }

    private static Map<String, Object> guardian(Object id, String name, boolean primary) {
        return body("id", id, "guardianName", name, "relationship", "MOTHER",
                "mobile", "0000000004", "isPrimaryContact", primary);
    }

    @Test
    void registerAndRead() {
        Map<String, Object> request = with(school.studentBody(classId, " 07 "),
                "bloodGroup", "O_POSITIVE", "firstName", "  Ana   Maria ", "address", "Line 1\nLine 2");
        Reply created = post(token, school.students(), request).expect(201);
        String path = school.students() + "/" + created.id();
        assertThat(created.headers().firstValue("location").orElse("")).endsWith(path);
        Reply read = get(token, path).expect(200);
        assertThat(read.at("/firstName").asString()).isEqualTo("Ana Maria");
        assertThat(read.at("/address").asString()).isEqualTo("Line 1\nLine 2");
        assertThat(read.at("/status").asString()).isEqualTo("ACTIVE");
        assertThat(read.at("/guardians").size()).isEqualTo(1);
        assertThat(read.at("/academicMappings/0/classId").asLong()).isEqualTo(classId);
        assertThat(read.at("/academicMappings/0/rollNumber").asString()).isEqualTo("07");
        get(token, school.students() + "/" + NOWHERE).expect(404);
        get(token, school.students() + "/0").expect(400);
        get(token, school.students() + "/abc").expect(400);
    }

    @Test
    void aStudentNeedsValidValues() {
        Map<String, Object> valid = school.studentBody(classId, null);
        for (String field : List.of("admissionNumber", "admissionDate", "firstName", "gender",
                "dateOfBirth", "guardians", "academicMapping")) {
            post(token, school.students(), with(valid, field, null)).invalid(field);
        }
        post(token, school.students(), with(valid, "dateOfBirth", today().toString()))
                .invalid("dateOfBirth");
        post(token, school.students(), with(valid, "admissionDate", "2010-01-01"))
                .invalid("validAdmissionDate");
        post(token, school.students(), with(valid, "guardians", List.of())).invalid("guardians");
        post(token, school.students(), with(valid, "guardians", List.of(
                guardian(null, "One", false)))).invalid("onePrimaryContact");
        post(token, school.students(), with(valid, "guardians", List.of(
                guardian(null, "One", true), guardian(null, "Two", true)))).invalid("onePrimaryContact");
        post(token, school.students(), with(valid, "guardians", Collections.nCopies(6,
                guardian(null, "One", false)))).invalid("guardians");
        post(token, school.students(), with(valid, "guardians", Arrays.asList((Object) null)))
                .expect(400);
        post(token, school.students(), with(valid, "guardians", List.of(
                guardian(null, " ", true)))).invalid("guardians[0].guardianName");
        post(token, school.students(), with(valid, "bloodGroup", "X")).error(400, "bloodGroup");
        post(token, school.students(), with(valid, "email", "x")).invalid("email");
        post(token, school.students(), with(valid, "dateOfBirth", "2014-02-30")).expect(400);
        assertThat(number("SELECT COUNT(*) FROM students WHERE admission_number = ?",
                valid.get("admissionNumber"))).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u2003", "\u3000"})
    void aNameOfOnlyUnicodeSpacesIsEmpty(String blank) {
        post(token, school.students(), with(school.studentBody(classId, null), "firstName", blank))
                .invalid("firstName");
        post(token, school.students(), with(school.studentBody(classId, null),
                "admissionNumber", blank)).invalid("admissionNumber");
    }

    /** The student and the guardians are saved first, and the class is refused last. */
    @Test
    void registrationIsAllOrNothing() {
        long students = number("SELECT COUNT(*) FROM students");
        long guardians = number("SELECT COUNT(*) FROM student_guardians");
        post(token, school.students(), school.studentBody(NOWHERE, null)).error(404, "class");
        long inactive = school.schoolClass("Closed " + next(), null, null);
        db.update("UPDATE school_classes SET status = 'INACTIVE' WHERE id = ?", inactive);
        post(token, school.students(), school.studentBody(inactive, null)).error(409, "inactive");
        school.student(classId, "R1");
        post(token, school.students(), school.studentBody(classId, "R1")).error(409, "roll number");
        assertThat(number("SELECT COUNT(*) FROM students")).isEqualTo(students + 1);
        assertThat(number("SELECT COUNT(*) FROM student_guardians")).isEqualTo(guardians + 1);
    }

    @Test
    void theAdmissionNumberIsUniqueInOneSchoolOnly() {
        Map<String, Object> request = school.studentBody(classId, null);
        post(token, school.students(), request).expect(201);
        post(token, school.students(), request).error(409, "admission number");
        TestSchool other = new TestSchool(this, "STUDENT_MGMT", "ACADEMIC_MGMT");
        long otherClass = other.schoolClass("Class 1", null, null);
        post(other.head.token(), other.students(), with(other.studentBody(otherClass, null),
                "admissionNumber", request.get("admissionNumber"))).expect(201);
    }

    @Test
    void updateDetailsGuardiansAndClass() {
        Map<String, Object> request = school.studentBody(classId, "U1");
        long id = post(token, school.students(), request).expect(201).id();
        String path = school.students() + "/" + id;
        long first = get(token, path).at("/guardians/0/id").asLong();
        long newClass = school.schoolClass("Class 6 " + next(), null, null);

        put(token, path, with(request, "firstName", "Changed",
                "guardians", List.of(guardian(first, "Kept", false), guardian(null, "Added", true)),
                "academicMapping", body("academicYearId", school.yearId, "classId", newClass)))
                .expect(200);
        Reply read = get(token, path);
        assertThat(read.at("/firstName").asString()).isEqualTo("Changed");
        assertThat(read.at("/guardians").findValuesAsString("guardianName"))
                .containsExactly("Added", "Kept");
        assertThat(read.at("/academicMappings").size()).isEqualTo(1);
        assertThat(read.at("/academicMappings/0/classId").asLong()).isEqualTo(newClass);

        // Left out: guardians and class stay
        put(token, path, with(request, "guardians", null, "academicMapping", null)).expect(200);
        assertThat(get(token, path).at("/guardians").size()).isEqualTo(2);

        put(token, path, with(request, "guardians", List.of(guardian(first, "A", true),
                guardian(first, "B", false)))).invalid("eachGuardianOnce");
        put(token, path, with(request, "guardians", List.of())).invalid("guardians");
        put(token, school.students() + "/" + NOWHERE, request).expect(404);
    }

    @Test
    void aFailedUpdateChangesNothing() {
        Map<String, Object> request = school.studentBody(classId, "F1");
        long id = post(token, school.students(), request).expect(201).id();
        String path = school.students() + "/" + id;
        String before = get(token, path).raw();
        put(token, path, with(request, "firstName", "Changed", "guardians", List.of(
                guardian(NOWHERE, "Unknown", true)))).expect(400);
        put(token, path, with(request, "firstName", "Changed", "guardians", List.of(
                guardian(null, "New", true)), "academicMapping",
                body("academicYearId", school.yearId, "classId", NOWHERE))).expect(404);
        assertThat(get(token, path).raw()).isEqualTo(before);
    }

    @Test
    void changeTheStatus() {
        long id = school.student(classId, null);
        String path = school.students() + "/" + id;
        patch(token, path + "/status", body("status", "TRANSFERRED")).expect(200);
        assertThat(get(token, path).at("/status").asString()).isEqualTo("TRANSFERRED");
        patch(token, path + "/status", body("status", "ACTIVE")).expect(200);
        patch(token, path + "/status", body()).invalid("status");
        patch(token, path + "/status", body("status", "GONE")).error(400, "status");
        patch(token, school.students() + "/" + NOWHERE + "/status", body("status", "ACTIVE"))
                .expect(404);
    }

    @Test
    void searchAndFilter() {
        long searched = school.schoolClass("Search " + next(), null, null);
        String mark = "Zz" + next();
        post(token, school.students(), with(school.studentBody(searched, "1"),
                "firstName", mark + "_100%")).expect(201);
        post(token, school.students(), with(school.studentBody(searched, "2"),
                "firstName", mark + "x100y")).expect(201);
        String list = school.students() + "?classId=" + searched;
        assertThat(get(token, list).expect(200).at("/totalElements").asInt()).isEqualTo(2);
        // "_" and "%" are normal characters
        assertThat(get(token, list + "&search=" + mark + "_100%25").expect(200)
                .at("/totalElements").asInt()).isEqualTo(1);
        assertThat(get(token, list + "&search=" + mark.toLowerCase()).at("/totalElements").asInt())
                .isEqualTo(2);
        assertThat(get(token, list + "&search='%20OR%201=1").expect(200)
                .at("/totalElements").asInt()).isZero();
        assertThat(get(token, list + "&status=INACTIVE").at("/totalElements").asInt()).isZero();
        assertThat(get(token, list + "&size=1&page=1").at("/content").size()).isEqualTo(1);
        get(token, list + "&status=X").expect(400);
        get(token, list + "&size=101").expect(400);
        get(token, list + "&search=" + "x".repeat(101)).expect(400);
        assertThat(get(token, school.students() + "?yearId=" + NOWHERE).status()).isIn(200, 404);
    }

    @Test
    void theSameRollNumberAtTheSameMoment() throws Exception {
        List<Callable<Reply>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Map<String, Object> request = school.studentBody(classId, "RACE");
            calls.add(() -> post(token, school.students(), request));
        }
        assertThat(together(calls).stream().map(Reply::status).sorted())
                .containsExactly(201, 409, 409, 409);
    }
}
