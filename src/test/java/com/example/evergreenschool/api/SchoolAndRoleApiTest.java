package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import com.example.evergreenschool.api.support.TestSchool.Person;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class SchoolAndRoleApiTest extends ApiTest {

    private static final String SCHOOLS = "/api/v1/schools";
    private static final String ROLES = "/api/v1/school-roles";

    private TestSchool school;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
    }

    // SCHOOLS

    @Test
    void createReadUpdateAndDeleteASchool() {
        int number = next();
        Reply created = post(root(), SCHOOLS, TestSchool.schoolBody(number)).expect(201);
        String path = SCHOOLS + "/" + created.id();
        assertThat(created.headers().firstValue("location").orElse("")).endsWith(path);
        assertThat(get(root(), path).expect(200).at("/email").asString())
                .isEqualTo("school" + number + "@example.com");

        put(root(), path, with(TestSchool.schoolBody(number), "city", " Mumbai ")).expect(200);
        assertThat(get(root(), path).at("/city").asString()).isEqualTo("Mumbai");

        delete(root(), path).expect(204);
        get(root(), path).expect(404);
        delete(root(), path).expect(404);
        put(root(), path, TestSchool.schoolBody(number)).expect(404);
        assertThat(number("SELECT COUNT(*) FROM schools WHERE id = ? AND deleted_at IS NOT NULL",
                created.id())).as("soft delete").isEqualTo(1);
    }

    @Test
    void theEmailOfASchoolIsUnique() {
        post(root(), SCHOOLS, with(TestSchool.schoolBody(school.number),
                "email", "SCHOOL" + school.number + "@example.com")).error(409, "already in use");
        long other = post(root(), SCHOOLS, TestSchool.schoolBody(next())).expect(201).id();
        put(root(), SCHOOLS + "/" + other, TestSchool.schoolBody(school.number)).expect(409);
    }

    @Test
    void aSchoolNeedsValidValues() {
        Map<String, Object> valid = TestSchool.schoolBody(next());
        for (String field : List.of("schoolName", "addressLine1", "city", "state", "country",
                "pincode", "contactPerson", "contactNumber", "email", "board", "schoolPackage",
                "activationStartDate", "activationEndDate", "status")) {
            post(root(), SCHOOLS, with(valid, field, null)).invalid(field);
        }
        post(root(), SCHOOLS, with(valid, "email", "no-email")).invalid("email");
        post(root(), SCHOOLS, with(valid, "contactNumber", "call me")).invalid("contactNumber");
        post(root(), SCHOOLS, with(valid, "schoolName", "x".repeat(201))).invalid("schoolName");
        post(root(), SCHOOLS, with(valid, "activationEndDate", "2000-01-01"))
                .invalid("validDateRange");
        post(root(), SCHOOLS, with(valid, "status", "OPEN")).error(400, "status");
        post(root(), SCHOOLS, with(valid, "activationStartDate", "0026-01-01")).expect(400);
    }

    @Test
    void schoolsAreListedInPages() {
        Reply page = get(root(), SCHOOLS + "?size=1&page=0").expect(200);
        assertThat(page.at("/content").size()).isEqualTo(1);
        assertThat(page.at("/totalElements").asInt()).isPositive();
        get(root(), SCHOOLS + "?sortBy=schoolName&direction=ASC").expect(200);
        get(root(), SCHOOLS + "?page=1000000&size=100").expect(200);
        get(root(), SCHOOLS + "?sortBy=nothing").error(400, "nothing");
        get(root(), SCHOOLS + "?sortBy=id;DROP").expect(400);
        for (String wrong : List.of("size=0", "size=101", "page=-1", "page=x", "direction=UP")) {
            get(root(), SCHOOLS + "?" + wrong).expect(400);
        }
        get(root(), SCHOOLS + "/0").expect(400);
        get(root(), SCHOOLS + "/99999999999999999999").expect(400);
        assertThat(get(school.head.token(), SCHOOLS + "/" + school.id).expect(200).id())
                .isEqualTo(school.id);
        get(school.head.token(), SCHOOLS + "/" + NOWHERE).expect(403);
    }

    @Test
    void aSchoolTellsHowFarItsSetupIs() {
        long id = post(root(), SCHOOLS, TestSchool.schoolBody(next())).expect(201).id();
        assertThat(setupStatus(id)).isEqualTo("MODULES_MISSING");

        // The modules alone are not enough: the principal could not use them
        put(root(), "/api/v1/school-modules/" + id,
                body("moduleIds", moduleIds("ROLE_MANAGEMENT"))).expect(200);
        String roles = ROLES + "/school/" + id;
        assertThat(setupStatus(id)).isEqualTo("MODULES_MISSING");

        long role = get(root(), roles).find("roleName", "Super Admin").path("id").asLong();
        long mapping = get(root(), "/api/v1/school-modules/" + id)
                .find("moduleKey", "ROLE_MANAGEMENT").path("id").asLong();
        put(root(), ROLES + "/" + role + "/modules",
                body("schoolModuleMappingIds", List.of(mapping))).expect(200);
        assertThat(setupStatus(id)).isEqualTo("PRINCIPAL_MISSING");

        assertThat(setupStatus(school.id)).isEqualTo("COMPLETE");
    }

    /** From the list, after checking that the single school says the same. */
    private String setupStatus(long id) {
        String single = get(root(), SCHOOLS + "/" + id).expect(200).at("/setupStatus").asString();
        for (var row : get(root(), SCHOOLS + "?size=100").expect(200).at("/content")) {
            if (row.path("id").asLong() == id) {
                assertThat(row.path("setupStatus").asString()).isEqualTo(single);
                return single;
            }
        }
        throw new AssertionError("School " + id + " is not in the list");
    }

    // MODULES

    @Test
    void modulesOfTheSystemAndOfASchool() {
        Reply all = get(root(), "/api/v1/modules").expect(200);
        assertThat(all.json().size()).isEqualTo(12);
        assertThat(all.find("moduleKey", "USER_MANAGEMENT").path("alwaysIncluded").asBoolean())
                .isTrue();
        assertThat(all.find("moduleKey", "FEE_MGMT").path("alwaysIncluded").asBoolean()).isFalse();
        assertThat(all.find("moduleKey", "FEE_MGMT").path("description").asString()).isNotBlank();
        TestSchool small = new TestSchool(this, "ROLE_MANAGEMENT", "LIBRARY");
        Reply bought = get(small.head.token(), "/api/v1/school-modules/" + small.id).expect(200);
        assertThat(bought.json().size()).isEqualTo(2);
        bought.find("moduleKey", "LIBRARY");
        get(root(), "/api/v1/school-modules/" + NOWHERE).expect(404);
    }

    @Test
    void theItAdminSetsWhatASchoolHasPurchased() {
        TestSchool small = new TestSchool(this, "ROLE_MANAGEMENT", "FEE_MGMT");
        String path = "/api/v1/school-modules/" + small.id;
        String head = small.head.token();
        List<Long> mappingOfFees = small.mappings("FEE_MGMT");
        get(head, small.fees() + "/types").expect(200);

        // Works at once, also for people who are logged in
        put(root(), path, body("moduleIds", moduleIds("ROLE_MANAGEMENT", "LIBRARY"))).expect(200);
        assertThat(get(head, path).json().findValuesAsString("moduleKey"))
                .containsExactlyInAnyOrder("ROLE_MANAGEMENT", "LIBRARY");
        get(head, small.fees() + "/types").expect(403);

        // Purchased again: the roles that had the module have it again
        put(root(), path, body("moduleIds", moduleIds("ROLE_MANAGEMENT", "FEE_MGMT"))).expect(200);
        assertThat(small.mappings("FEE_MGMT")).isEqualTo(mappingOfFees);
        get(head, small.fees() + "/types").expect(200);

        put(root(), path, body("moduleIds", List.of())).expect(200);
        assertThat(get(root(), path).expect(200).json().size()).isZero();
    }

    @Test
    void theModulesOfASchoolAreChecked() {
        TestSchool small = new TestSchool(this, "ROLE_MANAGEMENT");
        String path = "/api/v1/school-modules/" + small.id;

        // A school cannot give itself a module
        put(small.head.token(), path, body("moduleIds", moduleIds("FEE_MGMT"))).expect(403);

        // One wrong ID: nothing changes
        List<Long> wrong = new ArrayList<>(moduleIds("FEE_MGMT"));
        wrong.add(NOWHERE);
        put(root(), path, body("moduleIds", wrong)).error(400, "do not exist");
        put(root(), path, body("moduleIds", null)).invalid("moduleIds");
        put(root(), path, body("moduleIds", List.of(-1))).expect(400);
        assertThat(get(root(), path).json().findValuesAsString("moduleKey"))
                .containsExactly("ROLE_MANAGEMENT");

        put(root(), "/api/v1/school-modules/" + NOWHERE, body("moduleIds", List.of())).expect(404);
        delete(root(), SCHOOLS + "/" + small.id).expect(204);
        put(root(), path, body("moduleIds", moduleIds("FEE_MGMT"))).expect(404);
    }

    private List<Long> moduleIds(String... keys) {
        return Arrays.stream(keys)
                .map(key -> number("SELECT id FROM modules WHERE module_key = ?", key))
                .toList();
    }

    // ROLES

    @Test
    void createReadAndUpdateARole() {
        String token = school.head.token();
        String path = ROLES + "/school/" + school.id;
        String name = "Clerk " + next();
        post(token, path, body("roleName", "  " + name.replace(" ", "   ") + " ")).expect(201);
        long id = get(token, path).expect(200).find("roleName", name).path("id").asLong();
        assertThat(get(token, path + "/" + id).expect(200).at("/status").asString())
                .isEqualTo("ACTIVE");

        put(token, path + "/" + id, body("roleName", name, "status", "INACTIVE")).expect(200);
        assertThat(get(token, path + "/" + id).at("/status").asString()).isEqualTo("INACTIVE");

        post(token, path, body("roleName", name.toUpperCase())).error(409, "already exists");
        post(token, path, body("roleName", " ")).invalid("roleName");
        post(token, path, body("roleName", "x".repeat(151))).invalid("roleName");
        put(token, path + "/" + id, body("roleName", name, "status", "GONE")).invalid("status");
        put(token, path + "/" + NOWHERE, body("roleName", "X", "status", "ACTIVE")).expect(404);
        get(token, path + "/" + NOWHERE).expect(404);
    }

    @Test
    void aNewSchoolHasTheRoleOfItsHead() {
        long id = post(root(), SCHOOLS, TestSchool.schoolBody(next())).expect(201).id();
        String roles = ROLES + "/school/" + id;
        Reply first = get(root(), roles).expect(200);
        assertThat(first.json().size()).isEqualTo(1);
        assertThat(first.at("/0/roleName").asString()).isEqualTo("Super Admin");
        assertThat(first.at("/0/fixedRole").asBoolean()).isTrue();

        post(root(), roles, body("roleName", "Teacher")).expect(201);
        assertThat(get(root(), roles).find("roleName", "Teacher").path("fixedRole").asBoolean())
                .isFalse();
    }

    @Test
    void superAdminIsAFixedRole() {
        String path = ROLES + "/school/" + school.id;
        String token = school.head.token();
        post(token, path, body("roleName", "super  ADMIN")).error(403, "Only the IT admin");
        post(root(), path, body("roleName", "Super Admin")).error(409, "already exists");
        String fixed = path + "/" + school.superAdminRole;
        put(root(), fixed, body("roleName", "Boss", "status", "ACTIVE")).error(409, "fixed role");
        put(root(), fixed, body("roleName", "Super Admin", "status", "INACTIVE")).expect(409);
        put(root(), fixed, body("roleName", "Super Admin", "status", "ACTIVE")).expect(200);
        put(token, ROLES + "/" + school.superAdminRole + "/modules",
                body("schoolModuleMappingIds", school.mappings("LIBRARY")))
                .error(403, "Only the IT admin");
        long other = school.role("Other " + next(), root());
        put(root(), path + "/" + other, body("roleName", "Super Admin", "status", "ACTIVE"))
                .expect(409);

        post(root(), ROLES + "/school/" + NOWHERE, body("roleName", "Teacher")).expect(404);
    }

    @Test
    void theModulesOfARoleAreReplacedTogether() {
        String token = school.head.token();
        long role = school.role("Modules " + next(), token, "LIBRARY", "FEE_MGMT");
        String path = ROLES + "/" + role + "/modules";
        assertThat(get(token, path).expect(200).json().size()).isEqualTo(2);

        put(token, path, body("schoolModuleMappingIds", school.mappings("LIBRARY", "HRMS")))
                .expect(200);
        assertThat(get(token, path).json().findValuesAsString("moduleKey"))
                .containsExactlyInAnyOrder("LIBRARY", "HRMS");

        // One wrong ID: nothing changes
        List<Long> wrong = new ArrayList<>(school.mappings("FEE_MGMT"));
        wrong.add(NOWHERE);
        put(token, path, body("schoolModuleMappingIds", wrong)).error(400, "unavailable");
        assertThat(get(token, path).json().size()).isEqualTo(2);

        put(token, path, body("schoolModuleMappingIds", List.of())).expect(200);
        assertThat(get(token, path).expect(200).json().size()).isZero();
        put(token, path, body("schoolModuleMappingIds", null)).invalid("schoolModuleMappingIds");
        put(token, path, body("schoolModuleMappingIds", List.of(-1))).expect(400);
        put(token, ROLES + "/" + NOWHERE + "/modules", body("schoolModuleMappingIds", List.of()))
                .expect(404);
        get(token, ROLES + "/" + NOWHERE + "/modules").expect(404);
        get(root(), ROLES + "/" + NOWHERE + "/modules").expect(404);
    }

    @Test
    void aChangeOfRightsWorksWithoutANewLogin() {
        Person person = school.staff("LIBRARY");
        long role = number("SELECT role_id FROM user_role_mapping WHERE user_id = ?", person.id());
        get(person.token(), school.fees() + "/types").expect(403);
        put(root(), ROLES + "/" + role + "/modules",
                body("schoolModuleMappingIds", school.mappings("FEE_MGMT"))).expect(200);
        get(person.token(), school.fees() + "/types").expect(200);
        // Only possible for older data: a role that people have cannot be made inactive
        db.update("UPDATE school_roles SET status = 'INACTIVE' WHERE id = ?", role);
        get(person.token(), school.fees() + "/types").expect(403);
    }

    @Test
    void aRoleThatPeopleHaveCannotBeMadeInactive() {
        Person person = school.staff("LIBRARY");
        long role = number("SELECT role_id FROM user_role_mapping WHERE user_id = ?", person.id());
        String token = school.head.token();
        String path = ROLES + "/school/" + school.id + "/" + role;
        var inactive = body("roleName", "Unused " + next(), "status", "INACTIVE");

        patch(token, "/api/v1/users/" + person.id() + "/block", null).expect(200);
        assertThat(get(token, path).at("/userCount").asInt()).isEqualTo(1);
        put(token, path, inactive).error(409, "1 person has this role");
        assertThat(get(token, path).at("/status").asString()).isEqualTo("ACTIVE");

        delete(token, "/api/v1/users/" + person.id()).expect(204);
        assertThat(get(token, ROLES + "/school/" + school.id).json().valueStream()
                .filter(row -> row.path("id").asLong() == role)
                .findFirst().orElseThrow().path("userCount").asInt()).isZero();
        put(token, path, inactive).expect(200);
    }
}
