package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class ExamApiTest extends ApiTest {

    private TestSchool school;
    private String token;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        put(token, school.exams() + "/grades", FullSchool.gradesBody()).expect(200);
    }

    /** An open exam of one class with two students and a subject out of 50 and 20. */
    private final class Exam {
        final Person classTeacher = school.staff();
        final Person subjectTeacher = school.staff();
        final long classId = school.schoolClass("Exam " + next(), null, classTeacher.id());
        final long maths = school.subject(classId, "Maths", subjectTeacher.id());
        final long art = school.subject(classId, "Art", null);
        final long one = school.student(classId, "1");
        final long two = school.student(classId, "2");
        final long id = post(token, school.exams(), school.examBody("Exam " + next(), classId))
                .expect(201).id();
        final String path = school.exams() + "/" + id;
        final String room = path + "/classes/" + classId;
        final String marks = room + "/subjects/" + maths + "/marks";

        Exam open() {
            post(token, path + "/open", null).expect(200);
            put(classTeacher.token(), room + "/subjects", outOf(maths)).expect(200);
            return this;
        }

        Reply save(Object... entries) {
            return put(subjectTeacher.token(), marks, body("marks", List.of(entries)));
        }

        Exam lock() {
            save(mark(one, 40, 15), mark(two, 10, 20)).expect(200);
            post(classTeacher.token(), room + "/lock", null).expect(200);
            return this;
        }
    }

    private static Map<String, Object> outOf(long subject) {
        return body("subjects", List.of(body("subjectId", subject, "theoryMaxMarks", 50,
                "theoryPassingMarks", 20, "practicalMaxMarks", 20, "practicalPassingMarks", 5)));
    }

    private static Map<String, Object> mark(long student, Object theory, Object practical) {
        return body("studentId", student, "theory", theory, "practical", practical);
    }

    // GRADES

    @Test
    void grades() {
        TestSchool other = new TestSchool(this);
        String path = other.exams() + "/grades";
        String head = other.head.token();
        assertThat(get(head, path).expect(200).at("/grades").size()).isZero();
        put(head, path, body("grades", List.of(body("grade", "B", "minPercentage", 0),
                body("grade", "A", "minPercentage", "59.5")))).expect(200);
        assertThat(get(head, path).at("/grades/0/grade").asString()).isEqualTo("A");
        put(head, path, body("grades", List.of())).invalid("grades");
        put(head, path, body("grades", List.of(body("grade", "A", "minPercentage", 1))))
                .error(400, "start at 0");
        put(head, path, body("grades", List.of(body("grade", "A", "minPercentage", 0),
                body("grade", " a ", "minPercentage", 50)))).error(400, "only once");
        put(head, path, body("grades", List.of(body("grade", "A", "minPercentage", 0),
                body("grade", "B", "minPercentage", "0.00")))).error(400, "same percentage");
        put(head, path, body("grades", List.of(body("grade", "A", "minPercentage", 101))))
                .invalid("grades[0].minPercentage");
        get(head, path + "?yearId=" + NOWHERE).expect(404);
        assertThat(get(head, path).at("/grades").size()).isEqualTo(2);
    }

    // EXAMS

    @Test
    void createUpdateOpenAndDelete() {
        Exam exam = new Exam();
        Map<String, Object> request = school.examBody("Changed " + next(), exam.classId);
        put(token, exam.path, with(request, "description", " Text ")).expect(200);
        Reply read = get(token, exam.path).expect(200);
        assertThat(read.at("/description").asString()).isEqualTo("Text");
        assertThat(read.at("/status").asString()).isEqualTo("DRAFT");
        // Teachers do not see a draft
        assertThat(get(exam.classTeacher.token(), school.exams()).expect(200).json().toString())
                .doesNotContain("\"id\":" + exam.id + ",");
        get(exam.classTeacher.token(), exam.room).expect(403);
        post(token, exam.path + "/open", null).expect(200);
        post(token, exam.path + "/open", null).error(409, "already open");
        get(exam.classTeacher.token(), school.exams()).find("id", exam.id);
        delete(token, exam.path).expect(204);
        for (Reply reply : List.of(delete(token, exam.path), get(token, exam.path),
                put(token, exam.path, request), post(token, exam.path + "/open", null))) {
            reply.error(404, "exam");
        }
        assertThat(number("SELECT COUNT(*) FROM exam_classes WHERE exam_id = ?", exam.id)).isZero();
    }

    @Test
    void anExamNeedsValidValues() {
        long classId = school.schoolClass("Valid " + next(), null, null);
        String name = "Valid " + next();
        Map<String, Object> valid = school.examBody(name, classId);
        post(token, school.exams(), with(valid, "examName", " ")).invalid("examName");
        post(token, school.exams(), with(valid, "startDate", null)).invalid("startDate");
        post(token, school.exams(), with(valid, "classIds", List.of())).invalid("classIds");
        post(token, school.exams(), with(valid, "endDate", today().minusDays(1).toString()))
                .error(400, "end date");
        post(token, school.exams(), with(valid, "startDate",
                school.yearStart.minusDays(1).toString())).error(400, "academic year");
        // The exam is saved first, and then the class is refused
        post(token, school.exams(), with(valid, "classIds", List.of(classId, NOWHERE))).expect(404);
        assertThat(number("SELECT COUNT(*) FROM exams WHERE exam_name = ?", name)).isZero();
        post(token, school.exams(), valid).expect(201);
        post(token, school.exams(), with(valid, "examName", name.toUpperCase()))
                .error(409, "already exists");
        post(token, school.exams(), with(valid, "academicYearId", NOWHERE)).expect(404);
        get(token, school.exams() + "?yearId=" + NOWHERE).expect(404);
    }

    // SUBJECTS AND MARKS

    @Test
    void whatASubjectIsOutOf() {
        Exam exam = new Exam().open();
        String path = exam.room + "/subjects";
        String teacher = exam.classTeacher.token();
        put(teacher, path, outOf(NOWHERE)).error(400, "not an active subject");
        put(teacher, path, body("subjects", List.of())).invalid("subjects");
        put(teacher, path, body("subjects", List.of(body("subjectId", exam.maths))))
                .error(400, "maximum marks");
        put(teacher, path, body("subjects", List.of(body("subjectId", exam.maths,
                "theoryMaxMarks", 50)))).error(400, "both");
        put(teacher, path, body("subjects", List.of(body("subjectId", exam.maths,
                "theoryMaxMarks", 50, "theoryPassingMarks", 51)))).error(400, "passing marks");
        put(exam.subjectTeacher.token(), path, outOf(exam.maths)).error(403, "Only the class teacher");

        exam.save(mark(exam.one, 45, 10)).expect(200);
        put(teacher, path, body("subjects", List.of(body("subjectId", exam.maths,
                "theoryMaxMarks", 40, "theoryPassingMarks", 20, "practicalMaxMarks", 20,
                "practicalPassingMarks", 5)))).error(409, "more marks than the new maximum");
        // Maths is taken out, and its marks only after a confirmation
        put(teacher, path, outOf(exam.art)).error(409, "confirm");
        assertThat(number("SELECT COUNT(*) FROM exam_marks WHERE student_id = ?", exam.one)).isEqualTo(1);
        put(teacher, path + "?removeMarks=true", outOf(exam.art)).expect(200);
        assertThat(number("SELECT COUNT(*) FROM exam_marks WHERE student_id = ?", exam.one)).isZero();
    }

    @Test
    void marksAreAllOrNothing() {
        Exam exam = new Exam().open();
        Reply saved = exam.save(mark(exam.one, "40.5", 10)).expect(200);
        assertThat(saved.at("/entered").asInt()).isEqualTo(1);
        exam.save(mark(exam.one, 1, 1), mark(exam.two, 51, 1)).error(400, "more than the maximum");
        exam.save(mark(exam.one, 1, 1), mark(NOWHERE, 1, 1)).error(400, "not in this class");
        exam.save(mark(exam.one, 1, 1), mark(exam.one, 2, 2)).error(400, "only once");
        exam.save(with(mark(exam.one, 1, 1), "theoryAbsent", true)).error(400, "absent");
        exam.save(with(mark(exam.one, 1, 1), "notApplicable", true)).error(400, "does not apply");
        exam.save(mark(exam.one, -1, 1)).invalid("marks[0].theory");
        exam.save(mark(exam.one, "1.005", 1)).invalid("marks[0].theory");
        exam.save().invalid("marks");
        Reply read = get(exam.subjectTeacher.token(), exam.marks).expect(200);
        assertThat(read.at("/students/0/theory").asDouble()).isEqualTo(40.5);
        assertThat(read.at("/students/1/theory").isNull()).isTrue();
        // Only the ID: the marks are removed again
        exam.save(body("studentId", exam.one)).expect(200);
        assertThat(get(token, exam.marks).at("/students/0/theory").isNull()).isTrue();
        get(token, exam.room + "/subjects/" + exam.art + "/marks").error(409, "out of");
        get(token, exam.room + "/subjects/" + NOWHERE + "/marks").expect(404);
    }

    @Test
    void onlyTheTeachersOfTheClass() {
        Exam exam = new Exam().open();
        String stranger = school.staff().token();
        get(stranger, exam.room).expect(403);
        get(stranger, exam.marks).expect(403);
        put(stranger, exam.marks, body("marks", List.of(mark(exam.one, 1, 1)))).expect(403);
        // The subject teacher sees only the own subject, and cannot lock
        assertThat(get(exam.subjectTeacher.token(), exam.room).expect(200).at("/subjects").size())
                .isEqualTo(1);
        post(exam.subjectTeacher.token(), exam.room + "/lock", null).expect(403);
        get(exam.subjectTeacher.token(), exam.room + "/results").expect(403);
        get(token, exam.path + "/classes/" + NOWHERE).expect(404);
        get(exam.classTeacher.token(), exam.path + "/classes/" + NOWHERE).expect(403);
    }

    // LOCK AND RESULTS

    @Test
    void lockResultsAndReopen() {
        Exam exam = new Exam().open();
        String teacher = exam.classTeacher.token();
        exam.save(mark(exam.one, 40, 15)).expect(200);
        post(teacher, exam.room + "/lock", null).error(409, "Maths (1 student)");
        get(teacher, exam.room + "/results").error(409, "locked");
        // 10 of 50 is less than 20, so the second student fails with 30 of 70
        exam.save(mark(exam.two, 10, 20)).expect(200);
        post(teacher, exam.room + "/lock", null).expect(200);

        Reply results = get(teacher, exam.room + "/results").expect(200);
        assertThat(results.at("/totalStudents").asInt()).isEqualTo(2);
        assertThat(results.at("/passed").asInt()).isEqualTo(1);
        assertThat(results.at("/failed").asInt()).isEqualTo(1);
        Reply card = get(teacher, exam.path + "/students/" + exam.one + "/report-card").expect(200);
        assertThat(card.at("/student/percentage").asDouble()).isEqualTo(78.57);
        assertThat(card.at("/student/grade").asString()).isEqualTo("A");
        assertThat(card.at("/student/result").asString()).isEqualTo("PASS");
        get(token, exam.path + "/students/" + NOWHERE + "/report-card").expect(404);

        exam.save(mark(exam.one, 1, 1)).error(409, "locked");
        put(teacher, exam.room + "/subjects", outOf(exam.maths)).error(409, "locked");
        post(teacher, exam.room + "/lock", null).error(409, "locked");
        delete(token, exam.path).error(409, "Marks are already saved");
        // The attempt to delete changed nothing
        assertThat(get(teacher, exam.room + "/results").expect(200).at("/totalStudents").asInt())
                .isEqualTo(2);

        post(teacher, exam.room + "/reopen", null).expect(403);
        post(token, exam.room + "/reopen", null).expect(200);
        post(token, exam.room + "/reopen", null).error(409, "not locked");
        exam.save(mark(exam.one, 50, 20)).expect(200);
    }

    @Test
    void aResultStaysWhenTheStudentLeaves() {
        Exam exam = new Exam().open().lock();
        patch(token, school.students() + "/" + exam.one + "/status", body("status", "TRANSFERRED"))
                .expect(200);
        long later = school.student(exam.classId, "3");
        assertThat(get(token, exam.room + "/results").expect(200).at("/totalStudents").asInt())
                .isEqualTo(2);
        get(token, exam.path + "/students/" + exam.one + "/report-card").expect(200);
        get(token, exam.path + "/students/" + later + "/report-card").expect(404);
    }

    @Test
    void newGradesForLockedResultsNeedAConfirmation() {
        new Exam().open().lock();
        Map<String, Object> request = body("grades", List.of(body("grade", "Z" + next() % 1000,
                "minPercentage", 0), body("grade", "Y", "minPercentage", 90)));
        put(token, school.exams() + "/grades", request).error(409, "confirm");
        put(token, school.exams() + "/grades?changeLockedResults=true", request).expect(200);
        put(token, school.exams() + "/grades?changeLockedResults=true", FullSchool.gradesBody())
                .expect(200);
    }

    @Test
    void saveAndLockAtTheSameMoment() throws Exception {
        Exam exam = new Exam().open();
        exam.save(mark(exam.one, 40, 15), mark(exam.two, 30, 10)).expect(200);
        List<Callable<Reply>> calls = List.of(
                () -> post(exam.classTeacher.token(), exam.room + "/lock", null),
                () -> exam.save(body("studentId", exam.one)));
        List<Reply> replies = together(calls);
        // Never locked with a mark missing
        long locked = number("SELECT COUNT(*) FROM exam_classes WHERE exam_id = ? "
                + "AND status = 'LOCKED'", exam.id);
        long entered = number("SELECT COUNT(*) FROM exam_marks WHERE student_id IN (?, ?)",
                exam.one, exam.two);
        assertThat(replies.stream().map(Reply::status)).containsExactlyInAnyOrder(200, 409);
        assertThat(entered).isEqualTo(locked == 1 ? 2 : 1);
    }
}
