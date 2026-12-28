package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class CalendarApiTest extends ApiTest {

    private TestSchool school;
    private String token;
    private String path;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        path = "/api/v1/calendar/school/" + school.id;
    }

    @Test
    void createReadUpdateAndDeleteAnEvent() {
        LocalDate day = today().plusDays(20);
        Map<String, Object> request = body("heading", "Sports  day", "description", " Ground ",
                "startDate", day.toString(), "endDate", day.plusDays(2).toString());
        long id = post(token, path + "/events", request).expect(201).id();
        String employee = school.staff().token();
        JsonNode event = get(employee, path + "?from=" + day.plusDays(1) + "&to=" + day.plusDays(1))
                .expect(200).find("eventId", id);
        assertThat(event.path("heading").asString()).isEqualTo("Sports day");
        assertThat(event.path("startDate").asString()).isEqualTo(day.toString());

        post(token, path + "/events", request).error(409, "already has");
        put(token, path + "/events/" + id, with(request, "heading", "Drama")).expect(200);
        get(employee, path + "/upcoming").expect(200).find("heading", "Drama");
        delete(token, path + "/events/" + id).expect(204);
        delete(token, path + "/events/" + id).expect(404);
        put(token, path + "/events/" + id, request).expect(404);
    }

    @Test
    void holidaysOfSeveralDaysAreOneItem() {
        LocalDate day = today().plusDays(60);
        post(token, school.hrms() + "/holidays", body("holidayName", "Diwali",
                "startDate", day.toString(), "endDate", day.plusDays(3).toString())).expect(201);
        JsonNode item = get(token, path + "?from=" + day.plusDays(2) + "&to=" + day.plusDays(2))
                .expect(200).find("heading", "Diwali");
        assertThat(item.path("startDate").asString()).isEqualTo(day.toString());
        assertThat(item.path("endDate").asString()).isEqualTo(day.plusDays(3).toString());
        assertThat(item.path("type").asString()).isEqualTo("HOLIDAY");
    }

    @Test
    void wrongValues() {
        Map<String, Object> valid = body("heading", "X", "startDate", today().toString());
        post(token, path + "/events", with(valid, "heading", " ")).invalid("heading");
        post(token, path + "/events", with(valid, "heading", "x".repeat(151))).invalid("heading");
        post(token, path + "/events", with(valid, "startDate", null)).invalid("startDate");
        post(token, path + "/events", with(valid, "endDate", today().minusDays(1).toString()))
                .invalid("validPeriod");
        post(token, path + "/events", with(valid, "endDate", today().plusDays(101).toString()))
                .invalid("validPeriod");
        get(token, path + "?from=" + today() + "&to=" + today().minusDays(1)).expect(400);
        get(token, path + "?from=" + today() + "&to=" + today().plusDays(400)).expect(400);
        get(token, path + "?from=2026-02-30").expect(400);
        get(token, path + "?from=1900-01-01").expect(200);
        get(token, path + "?from=9999-12-31").expect(200);
        get(token, path + "/upcoming?limit=0").expect(400);
        get(token, path + "/upcoming?limit=51").expect(400);
        get(root(), "/api/v1/calendar/school/" + NOWHERE).expect(404);
    }
}
