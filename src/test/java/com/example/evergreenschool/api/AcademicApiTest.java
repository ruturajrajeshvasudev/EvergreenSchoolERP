package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class AcademicApiTest extends ApiTest {

    private TestSchool school;
    private String token;
    private Person teacher;
    private long archived;
    private long upcoming;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        teacher = school.staff();
        archived = school.year("ARCHIVED", school.yearStart.minusYears(1),
                school.yearStart.minusDays(1));
        upcoming = school.year("UPCOMING", school.yearEnd.plusDays(1),
                school.yearEnd.plusYears(1));
    }

    private String classes() {
        return school.academics() + "/classes";
    }

    private String subjects() {
        return school.academics() + "/subjects";
    }

    private Map<String, Object> update(String name, String section) {
        return body("className", name, "sectionName", section, "displayOrder", 1,
                "sectionCapacity", 30, "status", "ACTIVE");
    }

    @Test
    void yearsSummaryAndOptions() {
        assertThat(get(token, school.academics() + "/years").expect(200).json().size()).isEqualTo(3);
        String name = "Summary " + next();
        long before = get(token, school.academics() + "/summary").at("/classCount").asLong();
        long classId = school.schoolClass(name, "A", null);
        school.schoolClass(name, "B", null);
        assertThat(get(token, school.academics() + "/summary").expect(200)
                .at("/classCount").asLong()).isEqualTo(before + 1);
        Reply options = get(token, school.academics() + "/options").expect(200);
        assertThat(options.at("/selectedYearId").asLong()).isEqualTo(school.yearId);
        assertThat(options.at("/classes").findValuesAsString("id")).contains("" + classId);
        assertThat(get(token, school.academics() + "/options?yearId=" + upcoming).expect(200)
                .at("/classes").size()).isZero();
        for (String path : List.of("/summary", "/options", "/classes", "/subjects")) {
            get(token, school.academics() + path + "?yearId=" + NOWHERE).error(404, "academic year");
            get(token, school.academics() + path + "?yearId=0").expect(400);
        }
        TestSchool noYear = new TestSchool(this, "ACADEMIC_MGMT");
        db.update("DELETE FROM academic_years WHERE school_id = ?", noYear.id);
        get(noYear.head.token(), noYear.academics() + "/summary").error(404, "No current");
    }

    @Test
    void createReadAndUpdateAClass() {
        String name = "Class " + next();
        long id = school.schoolClass(name, "A", teacher.id());
        JsonNode read = get(token, classes()).expect(200).find("id", id);
        assertThat(read.at("/classTeacher/id").asLong()).isEqualTo(teacher.id());
        assertThat(get(teacher.token(), "/api/v1/users/me").at("/classTeacher").asBoolean()).isTrue();

        put(token, classes() + "/" + id, with(update(name, "B"), "status", "INACTIVE")).expect(200);
        read = get(token, classes()).find("id", id);
        assertThat(read.path("sectionName").asString()).isEqualTo("B");
        assertThat(read.path("status").asString()).isEqualTo("INACTIVE");
        assertThat(read.path("classTeacher").isNull()).isTrue();
        patch(token, classes() + "/" + id + "/class-teacher", body("teacherId", teacher.id()))
                .error(409, "inactive");
        put(token, classes() + "/" + id, update(name, "B")).expect(200);
        patch(token, classes() + "/" + id + "/class-teacher", body("teacherId", teacher.id()))
                .expect(200);
    }

    @Test
    void aClassNeedsValidValues() {
        Map<String, Object> valid = school.classBody("Valid " + next(), "A", null);
        for (String field : List.of("academicYearId", "className", "displayOrder",
                "sectionCapacity")) {
            post(token, classes(), with(valid, field, null)).invalid(field);
        }
        post(token, classes(), with(valid, "className", "   ")).invalid("className");
        post(token, classes(), with(valid, "sectionCapacity", 0)).invalid("sectionCapacity");
        post(token, classes(), with(valid, "displayOrder", -1)).invalid("displayOrder");
        post(token, classes(), with(valid, "academicYearId", archived)).error(409, "archived");
        post(token, classes(), with(valid, "academicYearId", NOWHERE)).expect(404);
        post(token, classes(), with(valid, "classTeacherId", NOWHERE)).error(404, "teacher");
        long id = school.schoolClass("Update " + next(), null, null);
        put(token, classes() + "/" + id, with(update("X", null), "status", null)).invalid("status");
        put(token, classes() + "/" + NOWHERE, update("X", null)).expect(404);
        patch(token, classes() + "/" + id + "/class-teacher", body("teacherId", NOWHERE)).expect(404);
        patch(token, classes() + "/" + NOWHERE + "/class-teacher",
                body("teacherId", teacher.id())).error(404, "class");
        patch(token, classes() + "/" + id + "/class-teacher", body()).invalid("teacherId");
    }

    /** Other kinds of spaces look empty to a person, but Java's trim() does not remove them. */
    @ParameterizedTest
    @ValueSource(strings = {"\u2003", "\u3000", "\u2028", " \u2003 "})
    void aNameOfOnlyUnicodeSpacesIsEmpty(String blank) {
        post(token, classes(), school.classBody(blank, null, null)).invalid("className");
        assertThat(number("SELECT COUNT(*) FROM school_classes WHERE school_id = ? "
                + "AND class_name = ''", school.id)).isZero();
    }

    @Test
    void sectionsOfAClassAreUniqueAndNotMixed() {
        String name = "Mixed " + next();
        school.schoolClass(name, "A", null);
        post(token, classes(), school.classBody(name.toUpperCase(), " a ", null)).expect(409);
        post(token, classes(), school.classBody(name, null, null)).error(409, "section");
        long other = school.schoolClass("Other " + name, null, null);
        put(token, classes() + "/" + other, update(name, null)).expect(409);
        put(token, classes() + "/" + other, update(name, "A")).expect(409);
    }

    @Test
    void whoCannotBeATeacher() {
        Person clerk = school.staff();
        db.update("UPDATE users SET staff_type = 'NON_TEACHING' WHERE id = ?", clerk.id());
        Person blocked = school.staff();
        patch(token, "/api/v1/users/" + blocked.id() + "/block", null).expect(200);
        long classId = school.schoolClass("Teachers " + next(), null, null);
        for (Person person : List.of(clerk, blocked)) {
            patch(token, classes() + "/" + classId + "/class-teacher",
                    body("teacherId", person.id())).expect(404);
            post(token, subjects(), body("classIds", List.of(classId), "subjectName", "S",
                    "subjectCode", "S", "teacherId", person.id())).expect(404);
        }
        assertThat(get(token, subjects() + "/teachers").expect(200).json().findValuesAsString("id"))
                .contains("" + teacher.id()).doesNotContain("" + clerk.id(), "" + blocked.id());
    }

    @Test
    void aSubjectForManyClassesIsAllOrNothing() {
        long one = school.schoolClass("Bulk " + next(), null, null);
        long two = school.schoolClass("Bulk " + next(), null, null);
        String code = "BULK" + next();
        Map<String, Object> request = body("classIds", List.of(one, two, two),
                "subjectName", "Science", "subjectCode", code, "teacherId", teacher.id());
        post(token, subjects(), request).expect(201);
        assertThat(number("SELECT COUNT(*) FROM subjects WHERE subject_code = ?", code)).isEqualTo(2);
        assertThat(get(teacher.token(), subjects() + "/mine").expect(200).json()
                .findValuesAsString("subjectCode")).contains(code);
        get(token, subjects() + "/teachers/" + teacher.id()).expect(200)
                .find("subjectCode", code);

        // The second class already has it, so the third does not get it either
        long three = school.schoolClass("Bulk " + next(), null, null);
        post(token, subjects(), with(request, "classIds", List.of(three, two)))
                .error(409, "already has");
        post(token, subjects(), with(request, "classIds", List.of(three, NOWHERE),
                "subjectCode", "N" + next())).expect(404);
        assertThat(number("SELECT COUNT(*) FROM subjects WHERE class_id = ?", three)).isZero();
    }

    @Test
    void updateASubjectAndItsTeacher() {
        long classId = school.schoolClass("Subject " + next(), null, null);
        long id = school.subject(classId, "History", null);
        String path = subjects() + "/" + id;
        patch(token, path + "/teacher", body("teacherId", teacher.id())).expect(200);
        put(token, path, body("subjectName", "Geography", "subjectCode", "GEO",
                "teacherId", teacher.id(), "status", "INACTIVE")).expect(200);
        JsonNode read = get(token, subjects()).expect(200).find("id", id);
        assertThat(read.path("subjectName").asString()).isEqualTo("Geography");
        patch(token, path + "/teacher", body("teacherId", teacher.id())).error(409, "inactive");
        patch(token, path + "/teacher", body("teacherId", NOWHERE)).expect(404);
        put(token, path, body("subjectName", "", "subjectCode", "GEO", "status", "ACTIVE"))
                .invalid("subjectName");
        put(token, subjects() + "/" + NOWHERE, body("subjectName", "X", "subjectCode", "X",
                "status", "ACTIVE")).expect(404);
        patch(token, subjects() + "/" + NOWHERE + "/teacher", body("teacherId", teacher.id()))
                .expect(404);
        get(token, subjects() + "/teachers/" + NOWHERE).expect(404);
        post(token, subjects(), body("classIds", List.of(), "subjectName", "X",
                "subjectCode", "X")).invalid("classIds");
    }

    @Test
    void anArchivedYearCannotBeChanged() {
        db.update("INSERT INTO school_classes (school_id, academic_year_id, class_name, display_order, "
                + "section_capacity, status, created_by, created_at, updated_at) "
                + "VALUES (?, ?, 'Old', 1, 10, 'ACTIVE', 1, NOW(6), NOW(6))", school.id, archived);
        long old = number("SELECT MAX(id) FROM school_classes WHERE academic_year_id = ?", archived);
        put(token, classes() + "/" + old, update("New", null)).error(409, "archived");
        patch(token, classes() + "/" + old + "/class-teacher", body("teacherId", teacher.id()))
                .error(409, "archived");
        post(token, subjects(), body("classIds", List.of(old), "subjectName", "X",
                "subjectCode", "X")).error(409, "archived");
        post(token, school.students(), with(school.studentBody(old, null), "academicMapping",
                body("academicYearId", archived, "classId", old))).error(409, "archived");
    }

    @Test
    void twoSectionsAtTheSameMoment() throws Exception {
        String name = "Race " + next();
        Callable<Reply> same = () -> post(token, classes(), school.classBody(name, "A", null));
        Callable<Reply> mixed = () -> post(token, classes(), school.classBody(name, null, null));
        List<Integer> statuses = together(List.of(same, same, mixed)).stream()
                .map(Reply::status).sorted().toList();
        assertThat(statuses).containsExactly(201, 409, 409);
    }
}
