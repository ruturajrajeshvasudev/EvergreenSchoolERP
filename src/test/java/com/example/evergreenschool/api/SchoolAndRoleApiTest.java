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

    // MODULES

    @Test
    void modulesOfTheSystemAndOfASchool() {
        assertThat(get(root(), "/api/v1/modules").expect(200).json().size()).isEqualTo(12);
        TestSchool small = new TestSchool(this, "ROLE_MANAGEMENT", "LIBRARY");
        Reply bought = get(small.head.token(), "/api/v1/school-modules/" + small.id).expect(200);
        assertThat(bought.json().size()).isEqualTo(2);
        bought.find("moduleKey", "LIBRARY");
        get(root(), "/api/v1/school-modules/" + NOWHERE).expect(404);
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
    void superAdminIsAFixedRole() {
        String path = ROLES + "/school/" + school.id;
        String token = school.head.token();
        post(token, path, body("roleName", "super  ADMIN")).error(403, "Only the IT admin");
        post(root(), path, body("roleName", "Super Admin")).error(409, "already exists");
        String fixed = path + "/" + school.superAdminRole;
        put(root(), fixed, body("roleName", "Boss", "status", "ACTIVE")).error(409, "fixed role");
        put(root(), fixed, body("roleName", "Super Admin", "status", "INACTIVE")).expect(409);
        put(root(), fixed, body("roleName", "Super Admin", "status", "ACTIVE")).expect(200);
        long other = school.role("Other " + next(), root());
        put(root(), path + "/" + other, body("roleName", "Super Admin", "status", "ACTIVE"))
                .expect(409);

        long empty = post(root(), SCHOOLS, TestSchool.schoolBody(next())).expect(201).id();
        post(root(), ROLES + "/school/" + empty, body("roleName", "Teacher"))
                .error(409, "must be Super Admin");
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
        String name = get(root(), ROLES + "/school/" + school.id + "/" + role)
                .at("/roleName").asString();
        put(root(), ROLES + "/school/" + school.id + "/" + role,
                body("roleName", name, "status", "INACTIVE")).expect(200);
        get(person.token(), school.fees() + "/types").expect(403);
    }
}
