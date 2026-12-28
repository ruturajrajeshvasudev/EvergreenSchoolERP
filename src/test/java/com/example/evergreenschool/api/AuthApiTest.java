package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class AuthApiTest extends ApiTest {

    private TestSchool school;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
    }

    private Reply withCsrf(String path, String... cookies) {
        String csrf = get(null, "/api/auth/csrf").expect(200).at("/token").asString();
        List<String> all = new ArrayList<>(List.of("XSRF-TOKEN=" + csrf));
        all.addAll(Arrays.asList(cookies));
        return call(null, "POST", path, null, "X-XSRF-TOKEN", csrf, "Cookie", String.join("; ", all));
    }

    @Test
    void loginGivesATokenAndSafeCookies() {
        Person person = school.staff();
        Reply reply = loginReply(person.username(), PASSWORD).expect(200);

        assertThat(reply.at("/tokenType").asString()).isEqualTo("Bearer");
        assertThat(reply.at("/expiresIn").asLong()).isEqualTo(900);
        assertThat(reply.at("/user/id").asLong()).isEqualTo(person.id());
        assertThat(reply.raw()).doesNotContainIgnoringCase("password").doesNotContain("$2a$");
        assertThat(reply.headers().allValues("set-cookie"))
                .filteredOn(cookie -> cookie.startsWith("refresh_token="))
                .singleElement().asString()
                .contains("HttpOnly", "SameSite=Strict", "Path=/api/auth");
        assertThat(reply.headers().firstValue("cache-control").orElse("")).contains("no-store");
        assertThat(get(reply.at("/accessToken").asString(), "/api/auth/me").expect(200).id())
                .isEqualTo(person.id());
        // Only a hash of the refresh token is stored
        String token = cookie(reply, "refresh_token").substring("refresh_token=".length());
        assertThat(number("SELECT COUNT(*) FROM refresh_tokens WHERE refresh_token_hash = ?", token))
                .isZero();
    }

    @Test
    void loginRefusesWrongPasswordsWithoutSayingWhy() {
        Person person = school.staff();
        String wrong = loginReply(person.username(), "Wrong@1234567").expect(401).raw();
        String unknown = loginReply("nobody" + next(), PASSWORD).expect(401).raw();
        assertThat(wrong).isEqualTo(unknown);
        loginReply("", PASSWORD).invalid("username");
        loginReply(person.username(), "").invalid("password");
        loginReply(person.username(), "x".repeat(73)).invalid("password");
        // 40 letters of 2 bytes are more than BCrypt reads
        loginReply(person.username(), "é".repeat(40)).expect(400);
        loginReply("' OR '1'='1", PASSWORD).expect(401);
    }

    @Test
    void loginNeedsTheCsrfToken() {
        call(null, "POST", "/api/auth/login", body("username", "root", "password", PASSWORD))
                .error(403, "CSRF");
        call(null, "POST", "/api/auth/login", body("username", "root", "password", PASSWORD),
                "X-XSRF-TOKEN", "wrong", "Cookie", "XSRF-TOKEN=other").error(403, "CSRF");
        call(null, "POST", "/api/auth/refresh", null).error(403, "CSRF");
        call(null, "POST", "/api/auth/logout", null).error(403, "CSRF");
    }

    @Test
    void refreshExchangesTheTokenOnce() {
        Reply login = loginReply(school.staff().username(), PASSWORD);
        String first = cookie(login, "refresh_token");
        Reply refreshed = withCsrf("/api/auth/refresh", first).expect(200);
        String second = cookie(refreshed, "refresh_token");

        assertThat(second).isNotEqualTo(first);
        get(refreshed.at("/accessToken").asString(), "/api/auth/me").expect(200);
        withCsrf("/api/auth/refresh", first).expect(401);
        withCsrf("/api/auth/refresh", second).expect(200);
        withCsrf("/api/auth/refresh").expect(401);
        withCsrf("/api/auth/refresh", "refresh_token=tooShort").expect(401);
        withCsrf("/api/auth/refresh", "refresh_token=" + "A".repeat(43)).expect(401);
    }

    @Test
    void aStolenRefreshTokenEndsTheSession() {
        Person person = school.staff();
        String old = cookie(loginReply(person.username(), PASSWORD), "refresh_token");
        Reply current = withCsrf("/api/auth/refresh", old).expect(200);
        // The first 30 seconds are for two tabs of one browser
        db.update("UPDATE refresh_tokens SET rotated_at = rotated_at - INTERVAL 1 MINUTE "
                + "WHERE user_id = ?", person.id());

        withCsrf("/api/auth/refresh", old).expect(401);
        get(current.at("/accessToken").asString(), "/api/auth/me").expect(401);
        withCsrf("/api/auth/refresh", cookie(current, "refresh_token")).expect(401);
    }

    @Test
    void anExpiredSessionEnds() {
        Person person = school.staff();
        Reply login = loginReply(person.username(), PASSWORD);
        db.update("UPDATE refresh_tokens SET expires_at = NOW(6) - INTERVAL 1 SECOND "
                + "WHERE user_id = ?", person.id());
        withCsrf("/api/auth/refresh", cookie(login, "refresh_token")).expect(401);
        get(login.at("/accessToken").asString(), "/api/auth/me").expect(401);
    }

    @Test
    void logoutEndsTheSessionAtOnce() {
        Person person = school.staff();
        Reply login = loginReply(person.username(), PASSWORD);
        Reply logout = withCsrf("/api/auth/logout", cookie(login, "refresh_token")).expect(204);

        assertThat(logout.headers().allValues("set-cookie"))
                .anyMatch(cookie -> cookie.startsWith("refresh_token=;") && cookie.contains("Max-Age=0"));
        get(login.at("/accessToken").asString(), "/api/auth/me").expect(401);
        // Without a cookie there is nothing to do
        withCsrf("/api/auth/logout").expect(204);
    }

    @Test
    void logoutAllEndsTheSession() {
        Person person = school.staff();
        post(person.token(), "/api/auth/logout-all", null).expect(204);
        get(person.token(), "/api/auth/me").expect(401);
        get(login(person.username()), "/api/auth/me").expect(200);
    }

    @Test
    void theFirstAdminCanBeRegisteredOnlyOnceAndWithTheSecret() {
        Map<String, Object> admin = body("firstName", "Second", "lastName", "Admin",
                "username", "admin" + next(), "password", PASSWORD);
        post(null, "/api/auth/register", admin).error(403, "not authorized");
        call(null, "POST", "/api/auth/register", admin, "X-Bootstrap-Secret", "wrong").expect(403);
        call(null, "POST", "/api/auth/register", admin,
                "X-Bootstrap-Secret", "test-only-bootstrap-secret").error(409, "already completed");
        call(null, "POST", "/api/auth/register", with(admin, "password", "short"),
                "X-Bootstrap-Secret", "test-only-bootstrap-secret").invalid("password");
        assertThat(number("SELECT COUNT(*) FROM users WHERE username = ?", admin.get("username")))
                .isZero();
    }

    @Test
    void theFirstAdminIsRegisteredInAnEmptyInstallation() {
        // For a moment there is no user without a school, as in a new installation
        db.update("UPDATE users SET school_id = ? WHERE username = 'root'", school.id);
        String username = "first" + next();
        try {
            Reply reply = call(null, "POST", "/api/auth/register",
                    body("firstName", " First ", "lastName", "Admin", "username", username,
                            "password", PASSWORD),
                    "X-Bootstrap-Secret", "test-only-bootstrap-secret").expect(201);
            assertThat(reply.at("/firstName").asString()).isEqualTo("First");
            assertThat(reply.raw()).doesNotContainIgnoringCase("password");
        } finally {
            db.update("DELETE FROM users WHERE username = ?", username);
            db.update("UPDATE users SET school_id = NULL WHERE username = 'root'");
        }
        get(root(), "/api/v1/modules").expect(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE", "SUSPENDED", "EXPIRED"})
    void aSchoolThatIsNotActiveLocksEverybodyOut(String status) {
        TestSchool closed = new TestSchool(this, "USER_MANAGEMENT");
        put(root(), "/api/v1/schools/" + closed.id,
                with(TestSchool.schoolBody(closed.number), "status", status)).expect(200);
        get(closed.head.token(), "/api/auth/me").expect(401);
        loginReply(closed.head.username(), PASSWORD).expect(401);
    }

    @Test
    void aSchoolOutsideItsActivationDatesLocksEverybodyOut() {
        TestSchool closed = new TestSchool(this, "USER_MANAGEMENT");
        put(root(), "/api/v1/schools/" + closed.id, with(TestSchool.schoolBody(closed.number),
                "activationEndDate", today().minusDays(1).toString())).expect(200);
        get(closed.head.token(), "/api/v1/users/me").expect(401);
        put(root(), "/api/v1/schools/" + closed.id, with(TestSchool.schoolBody(closed.number),
                "activationEndDate", today().toString())).expect(200);
        get(closed.head.token(), "/api/v1/users/me").expect(200);
    }
}
