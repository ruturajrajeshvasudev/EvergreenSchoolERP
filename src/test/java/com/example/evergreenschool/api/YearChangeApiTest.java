package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/** The change of the academic year is done with SQL procedures, and the APIs must work after it. */
class YearChangeApiTest extends ApiTest {

    @Test
    void theNewYearHasACopyAndTheOldDuesStay() {
        FullSchool school = new FullSchool(this);
        String token = school.head.token();
        LocalDate start = school.yearEnd.plusDays(1);
        db.update("CALL prepare_academic_year(?, '2099', '2099-label', ?, ?, NULL)",
                school.id, start, start.plusYears(1).minusDays(1));
        long newYear = number("SELECT id FROM academic_years WHERE school_id = ? "
                + "AND year_name = '2099'", school.id);
        assertThat(get(token, school.academics() + "/classes?yearId=" + newYear).expect(200)
                .json().size()).isEqualTo(1);
        assertThat(get(token, school.fees() + "/structures?yearId=" + newYear).expect(200)
                .at("/0/structures/0/totalAmount").asDouble()).isEqualTo(1000);

        db.update("CALL switch_academic_year(?, '2099')", school.id);
        assertThat(get(token, school.academics() + "/summary").expect(200).at("/yearName").asString())
                .isEqualTo("2099");
        assertThat(get(token, school.exams() + "/grades").expect(200).at("/grades").size()).isEqualTo(2);
        assertThat(get(token, school.timetable() + "/timings").expect(200).at("/periods").size())
                .isEqualTo(3);

        // 900 of last year is still open, and can be paid in the new year
        Reply account = get(token, school.fees() + "/students/" + school.studentId).expect(200);
        assertThat(account.at("/previousDues").asDouble()).isEqualTo(900);
        assertThat(get(token, school.fees() + "/students?onlyDue=true").expect(200)
                .find("studentId", school.studentId).path("previousDues").asDouble()).isEqualTo(900);
        post(token, school.fees() + "/payments",
                school.paymentBody(school.studentId, school.studentFeeId, "900")).expect(201);

        // The old year can be read, but not changed
        get(token, school.exams() + "/" + school.lockedExamId + "/classes/" + school.classId
                + "/results").expect(200);
        post(token, school.exams() + "/" + school.lockedExamId + "/classes/" + school.classId
                + "/reopen", null).error(409, "archived");
        put(token, school.exams() + "/grades?yearId=" + school.yearId,
                body("grades", List.of(body("grade", "X", "minPercentage", 0)))).error(409, "archived");
        put(token, school.timetable() + "/timings?yearId=" + school.yearId, TestSchool.timingBody())
                .error(409, "archived");
        post(token, school.timetable() + "/classes/" + school.classId + "/slots",
                body("slots", List.of(school.slotBody("FRIDAY")))).error(409, "archived");
        put(token, school.fees() + "/structures/" + school.structureId, body("structureName", "X",
                "status", "ACTIVE", "fees", List.of(body("feeTypeId", school.feeTypeId,
                        "amount", 1, "dueDate", today().toString())))).error(409, "archived");
        post(token, school.fees() + "/assignments", body("studentIds", List.of(school.studentId),
                "academicYearId", school.yearId, "feeStructureId", school.structureId))
                .error(409, "archived");
        get(school.teacher.token(), "/api/v1/attendance/classes/" + school.classId + "/students")
                .expect(403);
    }
}
