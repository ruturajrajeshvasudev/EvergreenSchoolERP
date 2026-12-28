package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;
import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;
import java.util.stream.*;

import static org.assertj.core.api.Assertions.assertThat;

class HrmsApiTest extends ApiTest {

    private static final String HR = "/api/v1/hrms";

    private TestSchool school;
    private String token;
    private long casual;
    private long maternity;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        casual = school.leaveType("Casual", "5", false, false);
        maternity = school.leaveType("Maternity", null, true, true);
    }

    /** A Monday in the future, a different week for every call, with six working days after it. */
    private static LocalDate monday(int weeks) {
        return today().with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY))
                .plusWeeks(weeks);
    }

    private Map<String, Object> leave(long type, LocalDate from, LocalDate to) {
        return body("leaveTypeId", type, "startDate", from.toString(), "endDate", to.toString(),
                "reason", "Family");
    }

    private Person workerOf(Person manager) {
        Person worker = school.staff();
        db.update("UPDATE users SET reporting_manager_id = ? WHERE id = ?", manager.id(), worker.id());
        return worker;
    }

    // SETTINGS, TYPES, HOLIDAYS

    @Test
    void settings() {
        TestSchool other = new TestSchool(this);
        String path = other.hrms() + "/settings";
        assertThat(get(other.head.token(), path).expect(200).at("/weeklyOffs/0").asString())
                .as("before anything is saved").isEqualTo("SUNDAY");
        put(other.head.token(), path, body("weeklyOffs", List.of("SATURDAY", "SUNDAY"),
                "leaveYearStartMonth", 1)).expect(200);
        put(other.head.token(), path, body("weeklyOffs", List.of(), "leaveYearStartMonth", 6))
                .expect(200);
        assertThat(get(other.head.token(), path).expect(200).at("/weeklyOffs").size()).isZero();
        put(other.head.token(), path, body("weeklyOffs", List.of(), "leaveYearStartMonth", 13))
                .invalid("leaveYearStartMonth");
        put(other.head.token(), path, body("weeklyOffs", null, "leaveYearStartMonth", 4))
                .invalid("weeklyOffs");
        put(other.head.token(), path, body("weeklyOffs", List.of("FUNDAY"),
                "leaveYearStartMonth", 4)).expect(400);
        put(other.head.token(), path, body("weeklyOffs", Arrays.asList((Object) null),
                "leaveYearStartMonth", 4)).expect(400);
        put(other.head.token(), path, body("weeklyOffs", Arrays.stream(DayOfWeek.values())
                .map(Enum::name).toList(), "leaveYearStartMonth", 4)).invalid("weeklyOffs");
    }

    @Test
    void leaveTypes() {
        String name = "Study " + next();
        long id = school.leaveType(name, "2.5", true, false);
        String path = school.hrms() + "/leave-types";
        Map<String, Object> request = body("typeName", name, "daysPerYear", "3",
                "needsHrApproval", false, "longLeave", false, "paid", false, "status", "INACTIVE");
        put(token, path + "/" + id, request).expect(200);
        assertThat(get(token, path).expect(200).find("id", id).path("status").asString())
                .isEqualTo("INACTIVE");
        post(token, path, with(request, "typeName", name.toUpperCase())).error(409, "already has");
        post(token, path, with(request, "typeName", "")).invalid("typeName");
        post(token, path, with(request, "daysPerYear", 0)).invalid("daysPerYear");
        post(token, path, with(request, "daysPerYear", "1.25")).invalid("daysPerYear");
        post(token, path, with(request, "daysPerYear", 367)).invalid("daysPerYear");
        post(token, path, with(request, "paid", null)).invalid("paid");
        put(token, path + "/" + NOWHERE, request).expect(404);
        post(school.staff().token(), HR + "/me/leaves", leave(id, monday(1), monday(1)))
                .error(400, "inactive");
    }

    @Test
    void holidays() {
        String path = school.hrms() + "/holidays";
        LocalDate start = today().plusMonths(8);
        post(token, path, body("holidayName", "Break", "startDate", start.toString(),
                "endDate", start.plusDays(4).toString())).error(201, "added: 5");
        // Two of these three days are new
        post(token, path, body("holidayName", "More", "startDate", start.plusDays(4).toString(),
                "endDate", start.plusDays(6).toString())).error(201, "added: 2");
        post(token, path, body("holidayName", "Again", "startDate", start.toString()))
                .error(409, "already holidays");
        Reply list = get(token, path + "?from=" + start + "&to=" + start.plusDays(6)).expect(200);
        assertThat(list.json().size()).isEqualTo(7);
        long id = list.at("/0/id").asLong();
        delete(token, path + "/" + id).expect(204);
        delete(token, path + "/" + id).expect(404);
        post(token, path, body("holidayName", "X", "startDate", start.toString(),
                "endDate", start.minusDays(1).toString())).invalid("validPeriod");
        post(token, path, body("holidayName", "X", "startDate", start.toString(),
                "endDate", start.plusDays(101).toString())).invalid("validPeriod");
        post(token, path, body("holidayName", "", "startDate", start.toString()))
                .invalid("holidayName");
        get(token, path + "?from=x").expect(400);
    }

    // LEAVE

    @Test
    void theManagerDecidesAndTheBalanceFollows() {
        Person manager = school.staff();
        Person worker = workerOf(manager);
        LocalDate start = monday(1);
        Reply applied = post(worker.token(), HR + "/me/leaves",
                leave(casual, start, start.plusDays(1))).expect(201);
        assertThat(applied.at("/days").asDouble()).isEqualTo(2);
        assertThat(applied.at("/status").asString()).isEqualTo("PENDING_MANAGER");
        String decision = HR + "/leaves/" + applied.id() + "/decision";

        assertThat(get(manager.token(), HR + "/approvals").expect(200).at("/totalElements").asInt())
                .isEqualTo(1);
        patch(worker.token(), decision, body("decision", "APPROVED")).error(403, "own leave");
        patch(school.staff().token(), decision, body("decision", "APPROVED")).expect(404);
        patch(token, decision, body("decision", "APPROVED")).error(403, "waiting for the reporting");
        patch(manager.token(), decision, body("decision", "REJECTED")).invalid("noteGiven");
        patch(manager.token(), decision, body("decision", "APPROVED")).expect(200);
        patch(manager.token(), decision, body("decision", "APPROVED")).error(409, "already approved");

        JsonNode balance = leaveBalance(worker);
        assertThat(balance.path("approvedDays").asDouble()).isEqualTo(2);
        assertThat(balance.path("availableDays").asDouble()).isEqualTo(3);
        assertThat(get(worker.token(), HR + "/me/leaves").expect(200).at("/totalElements").asInt())
                .isEqualTo(1);

        patch(worker.token(), HR + "/leaves/" + applied.id() + "/cancel", null).expect(200);
        patch(worker.token(), HR + "/leaves/" + applied.id() + "/cancel", null).expect(409);
        assertThat(leaveBalance(worker).path("availableDays").asDouble()).isEqualTo(5);
        get(token, school.hrms() + "/leave-balances?size=100").expect(200).find("userId", worker.id());
    }

    private JsonNode leaveBalance(Person person) {
        Reply reply = get(person.token(), HR + "/me/leave-balance").expect(200);
        return StreamSupport.stream(reply.at("/balances").spliterator(), false)
                .filter(row -> row.path("leaveTypeId").asLong() == casual).findFirst().orElseThrow();
    }

    @Test
    void someLeaveNeedsTheManagerAndThenHr() {
        Person manager = school.staff();
        Person worker = workerOf(manager);
        LocalDate start = monday(1);
        Reply applied = post(worker.token(), HR + "/me/leaves",
                leave(maternity, start, start.plusDays(13))).expect(201);
        assertThat(applied.at("/days").asInt()).as("a long leave counts every day").isEqualTo(14);
        String decision = HR + "/leaves/" + applied.id() + "/decision";
        assertThat(patch(manager.token(), decision, body("decision", "APPROVED")).expect(200)
                .at("/status").asString()).isEqualTo("PENDING_HR");
        patch(manager.token(), decision, body("decision", "APPROVED")).error(403, "waiting for HR");
        assertThat(patch(token, decision, body("decision", "APPROVED")).expect(200)
                .at("/status").asString()).isEqualTo("APPROVED");
        post(worker.token(), HR + "/me/leaves", with(leave(maternity, monday(5), monday(5)),
                "halfDay", true)).error(400, "half a day");
    }

    @Test
    void hrDecidesForABlockedManager() {
        Person manager = school.staff();
        Person worker = workerOf(manager);
        long id = post(worker.token(), HR + "/me/leaves", leave(casual, monday(1), monday(1)))
                .expect(201).id();
        patch(token, "/api/v1/users/" + manager.id() + "/block", null).expect(200);
        assertThat(get(token, HR + "/approvals?size=100").json().toString()).contains("\"id\":" + id);
        patch(token, HR + "/leaves/" + id + "/decision",
                body("decision", "REJECTED", "note", "Exams")).expect(200);
        assertThat(post(worker.token(), HR + "/me/leaves", leave(casual, monday(1), monday(1)))
                .expect(201).at("/status").asString()).isEqualTo("PENDING_HR");
    }

    @Test
    void leaveNeedsValidDatesAndABalance() {
        Person worker = school.staff();
        String path = HR + "/me/leaves";
        LocalDate start = monday(2);
        Map<String, Object> valid = leave(casual, start, start);
        post(worker.token(), path, with(valid, "leaveTypeId", null)).invalid("leaveTypeId");
        post(worker.token(), path, with(valid, "reason", " ")).invalid("reason");
        post(worker.token(), path, with(valid, "endDate", start.minusDays(1).toString()))
                .invalid("validPeriod");
        post(worker.token(), path, with(valid, "endDate", start.plusDays(1).toString(),
                "halfDay", true)).invalid("validHalfDay");
        post(worker.token(), path, with(valid, "leaveTypeId", NOWHERE)).expect(400);
        post(worker.token(), path, leave(casual, start.minusDays(1), start.minusDays(1)))
                .error(400, "no working day");
        post(worker.token(), path, leave(casual, today().minusDays(40), today().minusDays(40)))
                .error(400, "30 days");
        post(worker.token(), path, leave(casual, today().plusYears(2), today().plusYears(2)))
                .error(400, "one year");
        // Monday to Sunday is six working days, and there are five
        post(worker.token(), path, leave(casual, start, start.plusDays(6)))
                .error(409, "Requested: 6, available: 5");
        post(worker.token(), path, with(valid, "halfDay", true)).expect(201);
        post(worker.token(), path, valid).error(409, "already a leave request");
        post(token, school.hrms() + "/leaves", valid).error(400, "select an employee");
        post(token, school.hrms() + "/leaves", with(valid, "userId", NOWHERE)).expect(404);
        patch(token, HR + "/leaves/" + NOWHERE + "/cancel", null).expect(404);
        patch(token, HR + "/leaves/" + NOWHERE + "/decision", body("decision", "APPROVED")).expect(404);
        patch(token, HR + "/leaves/1/decision", body()).invalid("decision");
    }

    @Test
    void aNewHolidayGivesLeaveDaysBack() {
        Person worker = school.staff();
        LocalDate start = monday(3);
        long id = post(worker.token(), HR + "/me/leaves", leave(casual, start, start.plusDays(2)))
                .expect(201).id();
        String days = "SELECT days * 10 FROM leave_requests WHERE id = ?";
        post(token, school.hrms() + "/holidays", body("holidayName", "Eid",
                "startDate", start.plusDays(1).toString())).expect(201);
        assertThat(number(days, id)).isEqualTo(20);
        long holiday = number("SELECT id FROM holidays WHERE school_id = ? AND holiday_date = ?",
                school.id, start.plusDays(1));
        delete(token, school.hrms() + "/holidays/" + holiday).expect(204);
        assertThat(number(days, id)).isEqualTo(30);
    }

    @Test
    void twoRequestsAtTheSameMomentCannotUseTheSameDays() throws Exception {
        Person worker = school.staff();
        LocalDate one = monday(4);
        LocalDate two = monday(5);
        // Three days each, and there are five
        List<Reply> replies = together(List.of(
                () -> post(worker.token(), HR + "/me/leaves", leave(casual, one, one.plusDays(2))),
                () -> post(worker.token(), HR + "/me/leaves", leave(casual, two, two.plusDays(2)))));
        assertThat(replies.stream().map(Reply::status)).containsExactlyInAnyOrder(201, 409);
    }

    @Test
    void theListForHrIsFiltered() {
        Person worker = school.staff();
        long id = post(token, school.hrms() + "/leaves", with(leave(casual, monday(6), monday(6)),
                "userId", worker.id())).expect(201).id();
        String path = school.hrms() + "/leaves?userId=" + worker.id();
        assertThat(get(token, path).expect(200).find("id", id).path("employeeName").asString())
                .contains("Last");
        assertThat(get(token, path + "&status=APPROVED,REJECTED").expect(200)
                .at("/totalElements").asInt()).isZero();
        assertThat(get(token, path + "&from=" + monday(7)).at("/totalElements").asInt()).isZero();
        get(token, path + "&status=X").expect(400);
    }

    // ATTENDANCE OF THE STAFF

    @Test
    void markAndCorrectADay() {
        Person one = school.staff();
        Person two = school.staff();
        String path = school.hrms() + "/attendance";
        String day = lastWorkingDay().toString();
        put(token, path, body("date", day, "entries", List.of(
                body("userId", one.id(), "status", "PRESENT"),
                body("userId", two.id(), "status", "ABSENT")))).expect(200);
        put(token, path, body("date", day, "entries", List.of(
                body("userId", two.id(), "status", "HALF_DAY")))).expect(200);
        Reply sheet = get(token, path + "?date=" + day).expect(200);
        assertThat(sheet.at("/employees").toString())
                .contains("\"userId\":" + one.id(), "\"userId\":" + two.id());
        Reply mine = get(two.token(), HR + "/me/attendance?month=" + YearMonth.from(lastWorkingDay()))
                .expect(200);
        assertThat(mine.at("/totals/presentDays").asDouble()).isEqualTo(0.5);
        get(token, path + "/report?size=100&month=" + YearMonth.from(lastWorkingDay())).expect(200)
                .find("userId", two.id());

        // One wrong employee: nobody is saved
        put(token, path, body("date", day, "entries", List.of(
                body("userId", one.id(), "status", "ABSENT"),
                body("userId", NOWHERE, "status", "ABSENT")))).error(400, "not working");
        assertThat(number("SELECT COUNT(*) FROM staff_attendance WHERE user_id = ? "
                + "AND status = 'PRESENT'", one.id())).isEqualTo(1);
    }

    @Test
    void daysThatCannotBeMarked() {
        Person worker = school.staff();
        String path = school.hrms() + "/attendance";
        List<Object> entry = List.of(body("userId", worker.id(), "status", "PRESENT"));
        put(token, path, body("date", today().plusDays(1).toString(), "entries", entry))
                .error(400, "future");
        put(token, path, body("date", today().with(java.time.temporal.TemporalAdjusters
                .previous(DayOfWeek.SUNDAY)).toString(), "entries", entry)).error(409, "day off");
        put(token, path, body("date", lastWorkingDay().toString(), "entries", List.of()))
                .invalid("entries");
        put(token, path, body("date", lastWorkingDay().toString(), "entries",
                List.of(entry.get(0), entry.get(0)))).invalid("everyEmployeeOnce");
        get(token, path + "/report?month=" + YearMonth.now().plusMonths(1)).error(400, "month");
        get(token, path + "/report?month=2026-13").expect(400);
        get(worker.token(), HR + "/me/attendance?month=1900-01").expect(200);
    }

    @Test
    void approvedLeaveAndPresenceExcludeEachOther() {
        String day = lastWorkingDay().toString();
        String path = school.hrms() + "/attendance";
        Person onLeave = school.staff();
        long id = post(token, school.hrms() + "/leaves", with(leave(casual, lastWorkingDay(),
                lastWorkingDay()), "userId", onLeave.id())).expect(201).id();
        // The Super Admin of the school is the manager here
        patch(token, HR + "/leaves/" + id + "/decision", body("decision", "APPROVED")).expect(200);
        put(token, path, body("date", day, "entries",
                List.of(body("userId", onLeave.id(), "status", "PRESENT")))).error(409, "approved leave");
        patch(onLeave.token(), HR + "/leaves/" + id + "/cancel", null).error(409, "already started");
        patch(token, HR + "/leaves/" + id + "/cancel", null).expect(200);
        put(token, path, body("date", day, "entries",
                List.of(body("userId", onLeave.id(), "status", "PRESENT")))).expect(200);
        post(onLeave.token(), HR + "/me/leaves", leave(casual, lastWorkingDay(), lastWorkingDay()))
                .error(409, "marked present");
    }
}
