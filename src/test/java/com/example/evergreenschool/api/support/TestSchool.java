package com.example.evergreenschool.api.support;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.example.evergreenschool.api.support.ApiTest.body;
import static com.example.evergreenschool.api.support.ApiTest.next;
import static com.example.evergreenschool.api.support.ApiTest.today;

/**
 * One school, made through the real APIs. Only purchased modules and academic years are added
 * with SQL: there is no API for years, and the one for modules replaces the whole list.
 */
public class TestSchool {

    public static final List<String> MODULES = List.of(
            "STUDENT_MGMT", "HRMS", "ATTENDANCE", "FEE_MGMT", "COMMUNICATION", "LIBRARY",
            "EXPENSE_MGMT", "USER_MANAGEMENT", "ROLE_MANAGEMENT", "ACADEMIC_MGMT",
            "TIMETABLE_MGMT", "EXAMINATION");

    public final ApiTest api;
    public final int number = next();
    public final long id;
    public final long superAdminRole;
    public final long yearId;
    public final LocalDate yearStart = today().minusMonths(6).withDayOfMonth(1);
    public final LocalDate yearEnd = yearStart.plusYears(1).minusDays(1);
    public final Person head;

    public record Person(long id, String username, String token) {
    }

    /** A school with every module, and a head who has all of them. */
    public TestSchool(ApiTest api) {
        this(api, MODULES.toArray(String[]::new));
    }

    public TestSchool(ApiTest api, String... modules) {
        this.api = api;
        this.id = api.post(api.root(), "/api/v1/schools", schoolBody(number)).expect(201).id();
        if (modules.length > 0) {
            buy(modules);
        }
        this.yearId = year("CURRENT", yearStart, yearEnd);
        this.superAdminRole = api.number("SELECT id FROM school_roles WHERE school_id = ? "
                + "AND role_name = 'Super Admin'", id);
        selectModules(superAdminRole, api.root(), modules);
        this.head = person(api.root(), "head" + number, superAdminRole);
    }

    public static Map<String, Object> schoolBody(int number) {
        return body("schoolName", "Test School " + number, "addressLine1", "1 Test Road",
                "city", "Pune", "state", "Maharashtra", "country", "India", "pincode", "411001",
                "contactPerson", "Office", "contactNumber", "+91 00000 00001",
                "email", "school" + number + "@example.com", "board", "CBSE",
                "schoolPackage", "PREMIUM", "activationStartDate", today().minusYears(1).toString(),
                "activationEndDate", today().plusYears(2).toString(), "status", "ACTIVE");
    }

    public void buy(String... modules) {
        for (String module : modules) {
            api.db.update("INSERT INTO school_module_mapping (school_id, module_id, status) "
                    + "SELECT ?, id, 'ACTIVE' FROM modules WHERE module_key = ?", id, module);
        }
    }

    public long year(String status, LocalDate start, LocalDate end) {
        String name = status + "-" + start;
        api.db.update("INSERT INTO academic_years (school_id, year_name, year_label, start_date, "
                        + "end_date, status, created_by, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 1, NOW(6), NOW(6))",
                id, name, "L" + start, start, end, status);
        return api.number("SELECT id FROM academic_years WHERE school_id = ? AND year_name = ?",
                id, name);
    }

    // ROLES AND PEOPLE

    public long role(String name, String token, String... modules) {
        api.post(token, "/api/v1/school-roles/school/" + id, body("roleName", name)).expect(201);
        long roleId = api.number(
                "SELECT id FROM school_roles WHERE school_id = ? AND role_name = ?", id, name);
        selectModules(roleId, token, modules);
        return roleId;
    }

    private void selectModules(long roleId, String token, String... modules) {
        api.put(token, "/api/v1/school-roles/" + roleId + "/modules",
                body("schoolModuleMappingIds", mappings(modules))).expect(200);
    }

    public List<Long> mappings(String... modules) {
        return Arrays.stream(modules).map(module -> api.number(
                "SELECT sm.id FROM school_module_mapping sm INNER JOIN modules m "
                        + "ON m.id = sm.module_id WHERE sm.school_id = ? AND m.module_key = ?",
                id, module)).toList();
    }

    public Map<String, Object> personBody(String username, Long... roles) {
        return body("schoolId", id, "firstName", "First" + username, "lastName", "Last",
                "username", username, "password", ApiTest.PASSWORD, "gender", "FEMALE",
                "mobile", "0000000001", "roleIds", List.of(roles));
    }

    private Person person(String token, String username, Long... roles) {
        long userId = api.post(token, "/api/v1/users", personBody(username, roles))
                .expect(201).id();
        // As if they had already chosen an own password
        api.db.update("UPDATE users SET must_change_password = 0 WHERE id = ?", userId);
        return new Person(userId, username, api.login(username));
    }

    /** An employee with a role that has exactly these modules. No modules: no role at all. */
    public Person staff(String... modules) {
        String username = "staff" + next();
        return modules.length == 0
                ? person(api.root(), username)
                : person(api.root(), username, role("Role " + username, api.root(), modules));
    }

    // ACADEMICS

    public String academics() {
        return "/api/v1/academics/school/" + id;
    }

    public Map<String, Object> classBody(String name, String section, Long teacherId) {
        return body("academicYearId", yearId, "className", name, "sectionName", section,
                "room", "Room " + next(), "displayOrder", 1, "sectionCapacity", 40,
                "classTeacherId", teacherId);
    }

    public long schoolClass(String name, String section, Long teacherId) {
        api.post(head.token(), academics() + "/classes", classBody(name, section, teacherId))
                .expect(201);
        return api.number("SELECT MAX(id) FROM school_classes WHERE school_id = ?", id);
    }

    public long subject(long classId, String name, Long teacherId) {
        api.post(head.token(), academics() + "/subjects", body(
                "classIds", List.of(classId), "subjectName", name,
                "subjectCode", "C" + next(), "teacherId", teacherId)).expect(201);
        return api.number("SELECT MAX(id) FROM subjects WHERE class_id = ?", classId);
    }

    // STUDENTS

    public String students() {
        return "/api/v1/students/school/" + id;
    }

    public Map<String, Object> studentBody(long classId, String rollNumber) {
        int student = next();
        return body("admissionNumber", "ADM-" + student,
                "admissionDate", yearStart.toString(), "firstName", "Student" + student,
                "lastName", "Test", "gender", "MALE", "dateOfBirth", "2014-05-01",
                "guardians", List.of(body("guardianName", "Guardian" + student,
                        "relationship", "FATHER", "mobile", "0000000002",
                        "isPrimaryContact", true)),
                "academicMapping", body("academicYearId", yearId, "classId", classId,
                        "rollNumber", rollNumber));
    }

    public long student(long classId, String rollNumber) {
        return api.post(head.token(), students(), studentBody(classId, rollNumber))
                .expect(201).id();
    }

    // FEES

    public String fees() {
        return "/api/v1/fees/school/" + id;
    }

    public long feeType(String name, String frequency) {
        api.post(head.token(), fees() + "/types",
                body("feeName", name, "chargeFrequency", frequency)).expect(201);
        return api.number("SELECT id FROM fee_types WHERE school_id = ? AND fee_name = ?", id, name);
    }

    public long structure(long classId, String name, long typeId, String amount) {
        api.post(head.token(), fees() + "/structures", body("classIds", List.of(classId),
                "structureName", name, "fees", List.of(body("feeTypeId", typeId,
                        "amount", amount, "dueDate", today().toString())))).expect(201);
        return api.number("SELECT id FROM fee_structures WHERE class_id = ? AND structure_name = ?",
                classId, name);
    }

    public long assign(long structureId, long studentId) {
        api.post(head.token(), fees() + "/assignments", body("studentIds", List.of(studentId),
                "academicYearId", yearId, "feeStructureId", structureId)).expect(200);
        return api.number("SELECT MAX(id) FROM student_fees WHERE student_id = ? "
                + "AND fee_structure_id = ?", studentId, structureId);
    }

    public Map<String, Object> paymentBody(long studentId, long studentFeeId, String amount) {
        return body("studentId", studentId, "paymentDate", today().toString(),
                "paymentMode", "CASH",
                "items", List.of(body("studentFeeId", studentFeeId, "amount", amount)));
    }

    // HRMS

    public String hrms() {
        return "/api/v1/hrms/school/" + id;
    }

    public long leaveType(String name, String days, boolean needsHr, boolean longLeave) {
        api.post(head.token(), hrms() + "/leave-types", body("typeName", name,
                "daysPerYear", days, "needsHrApproval", needsHr, "longLeave", longLeave,
                "paid", true)).expect(201);
        return api.number("SELECT id FROM leave_types WHERE school_id = ? AND type_name = ?",
                id, name);
    }

    // TIMETABLE

    public String timetable() {
        return "/api/v1/timetable/school/" + id;
    }

    public static Map<String, Object> timingBody() {
        return body("startTime", "08:00", "endTime", "14:00", "periods", List.of(
                body("type", "PERIOD", "name", "Period 1", "startTime", "08:00", "endTime", "09:00"),
                body("type", "BREAK", "name", "Lunch", "startTime", "09:00", "endTime", "09:30"),
                body("type", "PERIOD", "name", "Period 2", "startTime", "09:30", "endTime", "10:30")));
    }

    public long period(String name) {
        return api.number("SELECT id FROM timetable_periods WHERE academic_year_id = ? "
                + "AND period_name = ?", yearId, name);
    }

    // EXAMS

    public String exams() {
        return "/api/v1/exams/school/" + id;
    }

    public Map<String, Object> examBody(String name, Long... classIds) {
        return body("examName", name, "startDate", today().toString(),
                "endDate", today().plusDays(5).toString(), "classIds", List.of(classIds));
    }
}
