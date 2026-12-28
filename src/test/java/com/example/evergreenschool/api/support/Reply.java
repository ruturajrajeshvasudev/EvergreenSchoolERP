package com.example.evergreenschool.api.support;

import tools.jackson.databind.JsonNode;

import java.net.http.HttpHeaders;
import java.util.Arrays;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** The answer to one HTTP call. */
public record Reply(String call, int status, HttpHeaders headers, String raw, JsonNode json) {

    /** Fails with the whole answer, so that the reason is in the test report. */
    public Reply expect(int... allowed) {
        assertThat(Arrays.stream(allowed).boxed().toList())
                .as("status of %s, which answered %s %s", call, status, raw)
                .contains(status);
        return this;
    }

    /** An error that a user can read. Every error of the backend must have a message. */
    public Reply error(int expected, String partOfMessage) {
        expect(expected);
        assertThat(message()).as("message of %s", call).containsIgnoringCase(partOfMessage);
        return this;
    }

    /** A validation error that names this field. */
    public Reply invalid(String field) {
        expect(400);
        assertThat(json.path("errors").propertyNames())
                .as("fields in the validation error of %s: %s", call, raw).contains(field);
        return this;
    }

    public String message() {
        return json.path("message").asString("");
    }

    public JsonNode at(String pointer) {
        return json.at(pointer);
    }

    public long id() {
        return json.path("id").asLong();
    }

    /** The first object of a list (or of the content of a page) with this value. */
    public JsonNode find(String field, Object value) {
        JsonNode list = json.isArray() ? json : json.path("content");
        return StreamSupport.stream(list.spliterator(), false)
                .filter(item -> item.path(field).asString("").equals(String.valueOf(value)))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "No " + field + "=" + value + " in the answer of " + call + ": " + raw));
    }
}
