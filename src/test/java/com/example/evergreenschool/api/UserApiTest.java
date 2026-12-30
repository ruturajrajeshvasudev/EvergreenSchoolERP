package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class UserApiTest extends ApiTest {

    private static final String USERS = "/api/v1/users";

    private TestSchool school;
    private String token;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
    }

    private Map<String, Object> profile() {
        return body("firstName", "Asha", "lastName", "Rao", "gender", "FEMALE",
                "mobile", "0000000003");
    }

    @Test
    void createAndReadAnEmployee() {
        long role = school.role("R" + next(), token, "LIBRARY");
        String username = "new" + next();
        Reply created = post(token, USERS, with(school.personBody(username, role),
                "schoolId", null, "email", "a@example.com", "dateOfBirth", "1990-05-01",
                "joiningDate", "2020-01-01", "staffType", "TEACHING",
                "employmentType", "FULL_TIME")).expect(201);
        assertThat(created.headers().firstValue("location").orElse(""))
                .endsWith(USERS + "/" + created.id());
        assertThat(created.raw()).doesNotContainIgnoringCase("password");

        Reply read = get(token, USERS + "/" + created.id()).expect(200);
        assertThat(read.at("/schoolId").asLong()).isEqualTo(school.id);
        assertThat(read.at("/reportingManagerId").asLong()).isEqualTo(school.head.id());
        assertThat(read.at("/employmentStatus").asString()).isEqualTo("ACTIVE");
        assertThat(read.at("/roles/0/id").asLong()).isEqualTo(role);
        get(token, USERS + "/school/" + school.id + "?size=100").expect(200)
                .find("username", username);
        assertThat(get(login(username), USERS + "/me").expect(200).at("/modules/0/moduleKey")
                .asString()).isEqualTo("LIBRARY");
    }

    @Test
    void anEmployeeNeedsValidValues() {
        Map<String, Object> valid = school.personBody("valid" + next());
        for (String field : List.of("firstName", "lastName", "username", "password", "gender",
                "mobile")) {
            post(token, USERS, with(valid, field, null)).invalid(field);
        }
        post(token, USERS, with(valid, "password", "x".repeat(11))).invalid("password");
        post(token, USERS, with(valid, "password", "x".repeat(73))).invalid("password");
        post(token, USERS, with(valid, "password", "é".repeat(40))).expect(400);
        post(token, USERS, with(valid, "mobile", "abc")).invalid("mobile");
        post(token, USERS, with(valid, "email", "abc")).invalid("email");
        post(token, USERS, with(valid, "gender", "NOT_SPECIFIED")).invalid("genderSelected");
        post(token, USERS, with(valid, "gender", "X")).error(400, "gender");
        post(token, USERS, with(valid, "dateOfBirth", today().toString())).invalid("dateOfBirth");
        post(token, USERS, with(valid, "joiningDate", "2020-02-01", "relievingDate", "2020-01-01"))
                .invalid("validEmploymentPeriod");
        post(token, USERS, with(valid, "roleIds", List.of(NOWHERE))).error(400, "roles");
        post(token, USERS, with(valid, "reportingManagerId", NOWHERE)).error(400, "manager");
        post(root(), USERS, with(valid, "schoolId", null)).error(400, "select a school");
        post(root(), USERS, with(valid, "schoolId", NOWHERE)).expect(404);
        assertThat(number("SELECT COUNT(*) FROM users WHERE username = ?", valid.get("username")))
                .isZero();
    }

    @Test
    void aFailedCreateLeavesNothingBehind() {
        String username = "half" + next();
        long role = school.role("R" + next(), token);
        post(token, USERS, school.personBody(username, NOWHERE)).expect(400);
        assertThat(number("SELECT COUNT(*) FROM users WHERE username = ?", username)).isZero();
        assertThat(number("SELECT COUNT(*) FROM user_role_mapping WHERE role_id = ?", role)).isZero();
    }

    @Test
    void usernamesAreUniqueInAllSchools() {
        Person person = school.staff();
        post(token, USERS, school.personBody(person.username())).error(409, "already exists");
        post(token, USERS, school.personBody(person.username().toUpperCase())).expect(409);
        TestSchool other = new TestSchool(this, "USER_MANAGEMENT");
        post(other.head.token(), USERS, other.personBody(person.username()))
                .error(409, "unavailable");
        post(token, USERS, school.personBody("root")).error(409, "unavailable");
    }

    @Test
    void updateReplacesTheProfileAndTheRoles() {
        Person person = school.staff("LIBRARY");
        String path = USERS + "/" + person.id();
        long role = school.role("R" + next(), token);
        put(token, path, with(profile(), "department", "Science", "roleIds", List.of(role)))
                .expect(200);
        Reply read = get(token, path);
        assertThat(read.at("/department").asString()).isEqualTo("Science");
        assertThat(read.at("/roles").size()).isEqualTo(1);
        assertThat(read.at("/roles/0/id").asLong()).isEqualTo(role);

        // Left out: the roles stay, and an optional field becomes empty
        put(token, path, profile()).expect(200);
        read = get(token, path);
        assertThat(read.at("/department").isNull()).isTrue();
        assertThat(read.at("/roles").size()).isEqualTo(1);
        put(token, path, with(profile(), "roleIds", List.of())).expect(200);
        assertThat(get(token, path).at("/roles").size()).isZero();

        put(token, path, with(profile(), "firstName", null)).invalid("firstName");
        put(token, USERS + "/" + NOWHERE, profile()).expect(404);
        get(token, USERS + "/" + NOWHERE).expect(404);
        get(token, USERS + "/0").expect(400);
    }

    @Test
    void nobodyRaisesTheirOwnRights() {
        Person manager = school.staff("USER_MANAGEMENT");
        long strong = school.role("R" + next(), token, "FEE_MGMT");
        put(manager.token(), USERS + "/" + manager.id(), with(profile(), "roleIds", List.of(strong)))
                .error(403, "own roles");
        put(manager.token(), USERS + "/" + manager.id(), profile()).expect(200);
        post(manager.token(), USERS, school.personBody("p" + next(), school.superAdminRole))
                .error(403, "Only the IT admin");
        Person other = school.staff();
        put(manager.token(), USERS + "/" + other.id(),
                with(profile(), "roleIds", List.of(school.superAdminRole))).expect(403);
        put(manager.token(), USERS + "/" + school.head.id(), with(profile(), "roleIds", List.of()))
                .expect(403);
        // Not even the phone number, and not by the head either
        for (String somebody : List.of(manager.token(), token)) {
            put(somebody, USERS + "/" + school.head.id(), profile())
                    .error(403, "Only the IT admin can change the Super Admin");
        }
        for (String action : List.of("block", "unblock")) {
            patch(manager.token(), USERS + "/" + school.head.id() + "/" + action, null)
                    .expect(action.equals("block") ? 403 : 409);
        }
        delete(manager.token(), USERS + "/" + school.head.id()).error(403, "Super Admin");
    }

    @Test
    void supervisorsCannotGoInACircle() {
        Person boss = school.staff();
        Person worker = school.staff();
        put(token, USERS + "/" + worker.id(), with(profile(), "reportingManagerId", boss.id()))
                .expect(200);
        put(token, USERS + "/" + boss.id(), with(profile(), "reportingManagerId", worker.id()))
                .error(400, "report to");
        put(token, USERS + "/" + boss.id(), with(profile(), "reportingManagerId", boss.id()))
                .error(400, "report to");
        put(root(), USERS + "/" + school.head.id(),
                with(profile(), "reportingManagerId", boss.id())).error(400, "Super Admin");
        assertThat(get(boss.token(), USERS + "/me").at("/manager").asBoolean()).isTrue();
    }

    @Test
    void blockUnblockDeleteAndComeBack() {
        Person person = school.staff("LIBRARY");
        String path = USERS + "/" + person.id();
        patch(token, path + "/block", null).expect(200);
        get(person.token(), USERS + "/me").expect(401);
        loginReply(person.username(), PASSWORD).expect(401);
        patch(token, path + "/block", null).error(409, "already blocked");
        post(token, USERS, school.personBody(person.username())).error(409, "blocked");

        patch(token, path + "/unblock", null).expect(200);
        patch(token, path + "/unblock", null).expect(409);
        // The token from before the block stays useless
        get(person.token(), USERS + "/me").expect(401);
        String newToken = login(person.username());

        delete(token, path).expect(204);
        get(newToken, USERS + "/me").expect(401);
        delete(token, path).expect(404);
        get(token, path).expect(404);

        // The same username again: the same person comes back, without the old roles
        Reply back = post(token, USERS, school.personBody(person.username())).expect(200);
        assertThat(back.id()).isEqualTo(person.id());
        assertThat(back.at("/roles").size()).isZero();
        login(person.username());

        patch(token, USERS + "/" + school.head.id() + "/block", null).error(400, "own account");
        delete(token, USERS + "/" + school.head.id()).error(400, "own account");
    }

    @Test
    void changeTheOwnPassword() {
        Person person = school.staff();
        String path = USERS + "/me/password";
        put(person.token(), path, body("currentPassword", "Wrong@1234567",
                "newPassword", "Another@12345")).error(400, "incorrect");
        put(person.token(), path, body("currentPassword", PASSWORD, "newPassword", PASSWORD))
                .error(400, "different");
        put(person.token(), path, body("currentPassword", PASSWORD, "newPassword", "short"))
                .invalid("newPassword");
        put(person.token(), path, body("currentPassword", PASSWORD, "newPassword", "Another@12345"))
                .expect(200);
        get(person.token(), USERS + "/me").expect(401);
        loginReply(person.username(), PASSWORD).expect(401);
        loginReply(person.username(), "Another@12345").expect(200);
    }

    @Test
    void aPersonHasOnlyOneRole() {
        long first = school.role("First " + next(), token, "LIBRARY");
        long second = school.role("Second " + next(), token, "FEE_MGMT");
        var two = List.of(first, second);
        post(token, USERS, with(school.personBody("p" + next()), "roleIds", two)).invalid("roleIds");

        long id = post(token, USERS, school.personBody("p" + next(), first)).expect(201).id();
        String path = USERS + "/" + id;
        put(token, path, with(profile(), "roleIds", two)).invalid("roleIds");
        put(token, path, with(profile(), "roleIds", List.of(second))).expect(200);
        assertThat(get(token, path).at("/roles").size()).isEqualTo(1);
        assertThat(get(token, path).at("/roles/0/id").asLong()).isEqualTo(second);
    }

    @Test
    void aPasswordFromSomebodyElseHasToBeChangedFirst() {
        String username = "new" + next();
        long role = school.role("Fees " + username, token, "FEE_MGMT", "USER_MANAGEMENT");
        long id = post(token, USERS, school.personBody(username, role)).expect(201).id();
        String fees = school.fees() + "/types";

        String first = login(username);
        assertThat(get(first, USERS + "/me").expect(200).at("/mustChangePassword").asBoolean())
                .isTrue();
        get(first, fees).error(403, "own password");
        get(first, USERS + "/" + id).error(403, "own password");
        put(first, USERS + "/" + id + "/password", body("newPassword", "Another@12345"))
                .error(403, "own password");

        put(first, USERS + "/me/password",
                body("currentPassword", PASSWORD, "newPassword", PASSWORD)).expect(400);
        get(first, fees).expect(403);
        put(first, USERS + "/me/password",
                body("currentPassword", PASSWORD, "newPassword", "Own@Password1")).expect(200);

        String own = loginReply(username, "Own@Password1").expect(200)
                .at("/accessToken").asString();
        assertThat(get(own, USERS + "/me").at("/mustChangePassword").asBoolean()).isFalse();
        get(own, fees).expect(200);

        // Changing the profile keeps it, a password from somebody else does not
        put(token, USERS + "/" + id, body("firstName", "New", "lastName", "Name",
                "gender", "MALE", "mobile", "0000000001")).expect(200);
        get(own, fees).expect(200);
        put(token, USERS + "/" + id + "/password", body("newPassword", PASSWORD)).expect(200);
        get(login(username), fees).error(403, "own password");
    }

    @Test
    void theRolesTellWhoTheHeadIs() {
        Person person = school.staff("LIBRARY");
        assertThat(get(token, USERS + "/" + school.head.id()).at("/roles/0/fixedRole").asBoolean())
                .isTrue();
        assertThat(get(token, USERS + "/" + person.id()).at("/roles/0/fixedRole").isBoolean())
                .isTrue();
        assertThat(get(token, USERS + "/school/" + school.id + "?size=100").expect(200)
                .at("/content/0/roles/0/fixedRole").asBoolean()).isFalse();
    }

    @Test
    void setThePasswordOfSomebodyElse() {
        Person person = school.staff();
        String path = USERS + "/" + person.id() + "/password";
        var newPassword = body("newPassword", "Another@12345");

        put(token, path, body("newPassword", "short")).invalid("newPassword");
        put(token, path, newPassword).expect(200);
        // Signed out everywhere, and only the new password works
        get(person.token(), USERS + "/me").expect(401);
        loginReply(person.username(), PASSWORD).expect(401);
        loginReply(person.username(), "Another@12345").expect(200);

        put(token, USERS + "/" + NOWHERE + "/password", newPassword).expect(404);
        put(token, USERS + "/" + school.head.id() + "/password", newPassword)
                .error(400, "current password");
    }

    @Test
    void onlyTheItAdminSetsThePasswordOfTheHead() {
        TestSchool other = new TestSchool(this, "USER_MANAGEMENT");
        String path = USERS + "/" + other.head.id() + "/password";
        var newPassword = body("newPassword", "Another@12345");

        put(other.staff("USER_MANAGEMENT").token(), path, newPassword)
                .error(403, "Only the IT admin can change the Super Admin");
        put(token, path, newPassword).expect(404);
        put(root(), path, newPassword).expect(200);
        loginReply(other.head.username(), "Another@12345").expect(200);
    }

    @Test
    void theListHasPages() {
        String path = USERS + "/school/" + school.id;
        Reply page = get(token, path + "?size=1").expect(200);
        assertThat(page.at("/content").size()).isEqualTo(1);
        assertThat(page.at("/content/0").has("address")).isFalse();
        get(token, path + "?size=0").expect(400);
        get(token, path + "?size=101").expect(400);
        get(token, path + "?page=-1").expect(400);
        get(root(), USERS + "/school/" + NOWHERE).expect(404);
        assertThat(get(root(), USERS + "/me").expect(200).at("/itAdmin").asBoolean()).isTrue();
    }

    @Test
    void oneUsernameForTwoPeopleAtTheSameMoment() throws Exception {
        String username = "race" + next();
        Callable<Reply> create = () -> post(token, USERS, school.personBody(username));
        assertThat(together(List.of(create, create, create)).stream().map(Reply::status))
                .containsExactlyInAnyOrder(201, 409, 409);
    }
}
