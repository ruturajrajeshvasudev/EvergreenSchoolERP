package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class FeeApiTest extends ApiTest {

    private TestSchool school;
    private String token;
    private long classId;
    private long typeId;

    @BeforeAll
    void makeSchool() {
        school = new TestSchool(this);
        token = school.head.token();
        classId = school.schoolClass("Class 5", "A", null);
        typeId = school.feeType("Tuition", "YEARLY");
    }

    private Map<String, Object> fee(long type, Object amount) {
        return body("feeTypeId", type, "amount", amount, "dueDate", today().toString());
    }

    private long paid(long feeId) {
        return db.queryForObject("SELECT paid_amount FROM student_fees WHERE id = ?",
                java.math.BigDecimal.class, feeId).longValueExact();
    }

    // FEE TYPES

    @Test
    void createReadAndUpdateAFeeType() {
        String name = "Bus " + next();
        long id = school.feeType(name, "SEMESTER");
        get(token, school.fees() + "/types").expect(200).find("feeName", name);
        String path = school.fees() + "/types/" + id;
        put(token, path, body("feeName", name, "chargeFrequency", "YEARLY", "status", "INACTIVE"))
                .expect(200);
        post(token, school.fees() + "/types", body("feeName", name.toUpperCase(),
                "chargeFrequency", "YEARLY")).error(409, "already");
        post(token, school.fees() + "/types", body("feeName", " ", "chargeFrequency", "YEARLY"))
                .invalid("feeName");
        post(token, school.fees() + "/types", body("feeName", "X", "chargeFrequency", "DAILY"))
                .error(400, "chargeFrequency");
        put(token, school.fees() + "/types/" + NOWHERE, body("feeName", "X",
                "chargeFrequency", "YEARLY", "status", "ACTIVE")).expect(404);
    }

    @Test
    void aFeeTypeInUseIsProtected() {
        String name = "Used " + next();
        long id = school.feeType(name, "YEARLY");
        long structure = school.structure(classId, "S" + next(), id, "10");
        String path = school.fees() + "/types/" + id;
        put(token, path, body("feeName", name, "chargeFrequency", "YEARLY", "status", "INACTIVE"))
                .error(409, "used in a fee structure");
        school.assign(structure, school.student(classId, null));
        put(token, path, body("feeName", name, "chargeFrequency", "SEMESTER", "status", "ACTIVE"))
                .error(409, "already charged");
    }

    // STRUCTURES

    @Test
    void aStructureForManyClassesIsAllOrNothing() {
        long one = school.schoolClass("Fee " + next(), null, null);
        long two = school.schoolClass("Fee " + next(), null, null);
        String name = "Annual " + next();
        Map<String, Object> request = body("classIds", List.of(one, two), "structureName", name,
                "fees", List.of(fee(typeId, "1500.50")));
        post(token, school.fees() + "/structures", request).expect(201);
        JsonNode read = get(token, school.fees() + "/structures").expect(200).find("classId", one);
        assertThat(read.at("/structures/0/totalAmount").asDouble()).isEqualTo(1500.50);

        long three = school.schoolClass("Fee " + next(), null, null);
        post(token, school.fees() + "/structures", with(request, "classIds", List.of(three, two)))
                .error(409, "already has");
        post(token, school.fees() + "/structures", with(request, "classIds", List.of(three, NOWHERE)))
                .expect(404);
        // The structure row is saved first, and then the fee is refused
        post(token, school.fees() + "/structures", with(request, "classIds", List.of(three),
                "fees", List.of(fee(typeId, 1), fee(NOWHERE, 1)))).expect(404);
        assertThat(number("SELECT COUNT(*) FROM fee_structures WHERE class_id = ?", three)).isZero();
        get(token, school.fees() + "/structures?yearId=" + NOWHERE).expect(404);
    }

    @Test
    void aStructureNeedsValidValues() {
        Map<String, Object> valid = body("classIds", List.of(classId), "structureName", "V" + next(),
                "fees", List.of(fee(typeId, 1)));
        String path = school.fees() + "/structures";
        post(token, path, with(valid, "classIds", List.of())).invalid("classIds");
        post(token, path, with(valid, "structureName", "")).invalid("structureName");
        post(token, path, with(valid, "fees", List.of())).invalid("fees");
        for (Object amount : Arrays.asList(null, 0, -1, "0.001", "123456789")) {
            post(token, path, with(valid, "fees", List.of(fee(typeId, amount))))
                    .invalid("fees[0].amount");
        }
        post(token, path, with(valid, "fees", List.of(fee(typeId, "abc")))).expect(400);
        post(token, path, with(valid, "fees", List.of(fee(typeId, 1), fee(typeId, 2))))
                .error(400, "more than once");
    }

    @Test
    void anUpdateReachesOnlyUnpaidFeesWhenAsked() {
        long id = school.structure(classId, "Update " + next(), school.feeType("U" + next(), "YEARLY"),
                "100");
        long type = number("SELECT fee_type_id FROM fee_structure_items WHERE fee_structure_id = ?", id);
        long unpaid = school.assign(id, school.student(classId, null));
        long payer = school.student(classId, null);
        long partlyPaid = school.assign(id, payer);
        post(token, school.fees() + "/payments", school.paymentBody(payer, partlyPaid, "10"))
                .expect(201);
        String path = school.fees() + "/structures/" + id;
        Map<String, Object> request = body("structureName", "Updated " + next(), "status", "ACTIVE",
                "fees", List.of(fee(type, 200)));
        String amount = "SELECT amount FROM student_fees WHERE id = ?";
        put(token, path, request).expect(200);
        assertThat(number(amount, unpaid)).isEqualTo(100);
        put(token, path, with(request, "updateUnpaid", true)).expect(200);
        assertThat(number(amount, unpaid)).isEqualTo(200);
        assertThat(number(amount, partlyPaid)).isEqualTo(100);

        put(token, path, with(request, "structureName", "Rolled back",
                "fees", List.of(fee(NOWHERE, 1)))).expect(404);
        assertThat(number("SELECT COUNT(*) FROM fee_structures WHERE structure_name = 'Rolled back'"))
                .isZero();
        put(token, school.fees() + "/structures/" + NOWHERE, request).expect(404);
        put(token, path, with(request, "status", null)).invalid("status");
    }

    // ASSIGN

    @Test
    void feesAreAssignedToAllOrNobodyAndNeverTwice() {
        long own = school.schoolClass("Assign " + next(), null, null);
        long structure = school.structure(own, "Assign", typeId, "500");
        List<Long> students = List.of(school.student(own, "1"), school.student(own, "2"));
        long outside = school.student(classId, null);
        Map<String, Object> request = body("studentIds", students, "academicYearId", school.yearId,
                "feeStructureId", structure);
        String path = school.fees() + "/assignments";
        String eligible = school.fees() + "/structures/" + structure + "/students";
        assertThat(get(token, eligible).expect(200).json().size()).isEqualTo(2);

        post(token, path, with(request, "studentIds", List.of(students.get(0), outside)))
                .error(400, "Nothing was assigned");
        assertThat(number("SELECT COUNT(*) FROM student_fees WHERE fee_structure_id = ?", structure))
                .isZero();

        Reply first = post(token, path, request).expect(200);
        assertThat(first.at("/successfullyAssigned").asInt()).isEqualTo(2);
        Reply again = post(token, path, request).expect(200);
        assertThat(again.at("/successfullyAssigned").asInt()).isZero();
        assertThat(again.at("/alreadyAssigned").asInt()).isEqualTo(2);
        assertThat(number("SELECT COUNT(*) FROM student_fees WHERE fee_structure_id = ?", structure))
                .isEqualTo(2);
        assertThat(get(token, eligible).at("/0/assignmentStatus").asString()).isEqualTo("ASSIGNED");

        post(token, path, with(request, "academicYearId", NOWHERE)).error(400, "another academic year");
        post(token, path, with(request, "feeStructureId", NOWHERE)).expect(404);
        post(token, path, with(request, "studentIds", List.of())).invalid("studentIds");
        post(token, path, with(request, "studentIds", Collections.nCopies(2001, 1)))
                .invalid("studentIds");
        get(token, school.fees() + "/structures/" + NOWHERE + "/students").expect(404);
        db.update("UPDATE fee_structures SET status = 'INACTIVE' WHERE id = ?", structure);
        post(token, path, request).error(409, "inactive");
    }

    @Test
    void theSameAssignmentAtTheSameMomentChargesOnce() throws Exception {
        long structure = school.structure(classId, "Race " + next(),
                school.feeType("Race " + next(), "YEARLY"), "50");
        long student = school.student(classId, null);
        Callable<Reply> assign = () -> post(token, school.fees() + "/assignments",
                body("studentIds", List.of(student), "academicYearId", school.yearId,
                        "feeStructureId", structure));
        together(Collections.nCopies(4, assign)).forEach(reply -> reply.expect(200));
        assertThat(number("SELECT COUNT(*) FROM student_fees WHERE student_id = ?", student))
                .isEqualTo(1);
    }

    // PAYMENTS

    @Test
    void aPaymentIsRecordedOnceWithOneReceipt() {
        long student = school.student(classId, null);
        long one = school.assign(school.structure(classId, "P" + next(),
                school.feeType("P" + next(), "YEARLY"), "300"), student);
        long two = school.assign(school.structure(classId, "P" + next(),
                school.feeType("P" + next(), "SEMESTER"), "200"), student);
        Map<String, Object> request = with(school.paymentBody(student, one, "1"), "items", List.of(
                body("studentFeeId", two, "amount", "50.25"),
                body("studentFeeId", one, "amount", "300")), "referenceNumber", " UPI   1 ");
        Reply saved = post(token, school.fees() + "/payments", request).expect(201);
        assertThat(saved.at("/amount").asDouble()).isEqualTo(350.25);

        Reply account = get(token, school.fees() + "/students/" + student).expect(200);
        assertThat(account.at("/totalAmount").asDouble()).isEqualTo(500);
        assertThat(account.at("/paidAmount").asDouble()).isEqualTo(350.25);
        assertThat(account.at("/dueAmount").asDouble()).isEqualTo(149.75);
        assertThat(account.at("/payments").size()).isEqualTo(2);
        JsonNode receipt = get(token, school.fees() + "/payments?studentId=" + student).expect(200)
                .find("receiptNumber", saved.at("/receiptNumber").asLong());
        assertThat(receipt.path("amount").asDouble()).isEqualTo(350.25);
        assertThat(receipt.path("referenceNumber").asString()).isEqualTo("UPI 1");
        JsonNode dues = get(token, school.fees() + "/students?onlyDue=true&size=100").expect(200)
                .find("studentId", student);
        assertThat(dues.path("dueAmount").asDouble()).isEqualTo(149.75);
    }

    @Test
    void aRefusedPaymentChangesNothing() {
        long student = school.student(classId, null);
        long one = school.assign(school.structure(classId, "Q" + next(),
                school.feeType("Q" + next(), "YEARLY"), "300"), student);
        long two = school.assign(school.structure(classId, "Q" + next(),
                school.feeType("Q" + next(), "YEARLY"), "200"), student);
        String path = school.fees() + "/payments";
        Map<String, Object> valid = school.paymentBody(student, one, "10");
        long counter = number("SELECT COALESCE(MAX(last_number), 0) FROM fee_receipt_counters "
                + "WHERE school_id = ?", school.id);

        post(token, path, with(valid, "items", List.of(body("studentFeeId", one, "amount", 10),
                body("studentFeeId", two, "amount", "200.01")))).error(409, "more than the balance");
        post(token, path, with(valid, "items", List.of(body("studentFeeId", one, "amount", 10),
                body("studentFeeId", NOWHERE, "amount", 1)))).expect(404);
        post(token, path, with(valid, "items", List.of(body("studentFeeId", one, "amount", 10),
                body("studentFeeId", one, "amount", 10)))).error(400, "more than once");
        post(token, path, with(valid, "studentId", school.student(classId, null))).expect(404);
        for (Object amount : Arrays.asList(null, 0, -5, "0.001")) {
            post(token, path, with(valid, "items", List.of(body("studentFeeId", one,
                    "amount", amount)))).invalid("items[0].amount");
        }
        post(token, path, with(valid, "paymentDate", today().plusDays(1).toString()))
                .invalid("paymentDate");
        post(token, path, with(valid, "paymentMode", "GOLD")).error(400, "paymentMode");
        post(token, path, with(valid, "items", List.of())).invalid("items");
        assertThat(paid(one)).isZero();
        assertThat(paid(two)).isZero();
        assertThat(number("SELECT COALESCE(MAX(last_number), 0) FROM fee_receipt_counters "
                + "WHERE school_id = ?", school.id)).as("no receipt number is lost").isEqualTo(counter);
    }

    /** The fee is already changed when the missing year is found, so it must be undone. */
    @Test
    void aPaymentWithoutACurrentYearIsRolledBack() {
        TestSchool other = new TestSchool(this);
        long otherClass = other.schoolClass("Class 1", null, null);
        long student = other.student(otherClass, null);
        long fee = other.assign(other.structure(otherClass, "S", other.feeType("T", "YEARLY"), "100"),
                student);
        db.update("UPDATE academic_years SET status = 'ARCHIVED' WHERE id = ?", other.yearId);
        post(other.head.token(), other.fees() + "/payments", other.paymentBody(student, fee, "10"))
                .error(409, "No current academic year");
        assertThat(paid(fee)).isZero();
        assertThat(number("SELECT COUNT(*) FROM fee_receipt_counters WHERE school_id = ?", other.id))
                .isZero();
    }

    @Test
    void twoPaymentsAtTheSameMomentCannotPayTooMuch() throws Exception {
        long student = school.student(classId, null);
        long fee = school.assign(school.structure(classId, "Z" + next(),
                school.feeType("Z" + next(), "YEARLY"), "100"), student);
        Callable<Reply> pay = () -> post(token, school.fees() + "/payments",
                school.paymentBody(student, fee, "60"));
        List<Reply> replies = together(Collections.nCopies(5, pay));
        assertThat(replies.stream().map(Reply::status).sorted())
                .containsExactly(201, 409, 409, 409, 409);
        assertThat(paid(fee)).isEqualTo(60);

        Callable<Reply> small = () -> post(token, school.fees() + "/payments",
                school.paymentBody(student, fee, "10"));
        List<Long> receipts = together(Collections.nCopies(4, small)).stream()
                .map(reply -> reply.expect(201).at("/receiptNumber").asLong()).toList();
        assertThat(receipts).doesNotHaveDuplicates();
        assertThat(paid(fee)).isEqualTo(100);
    }

    // ONE FEE OF ONE STUDENT

    @Test
    void correctAndCancelAFee() {
        long student = school.student(classId, null);
        long fee = school.assign(school.structure(classId, "C" + next(),
                school.feeType("C" + next(), "YEARLY"), "100"), student);
        String path = school.fees() + "/student-fees/" + fee;
        Map<String, Object> request = body("amount", 80, "dueDate", today().toString(),
                "status", "ACTIVE");
        put(token, path, request).error(400, "note");
        put(token, path, with(request, "note", "Discount")).expect(200);
        post(token, school.fees() + "/payments", school.paymentBody(student, fee, "30")).expect(201);
        put(token, path, with(request, "amount", 29, "note", "x")).error(409, "already paid");
        put(token, path, with(request, "status", "CANCELLED", "note", "x")).error(409, "payments");
        put(token, path, with(request, "amount", -1)).invalid("amount");
        put(token, school.fees() + "/student-fees/" + NOWHERE, request).expect(404);

        long other = school.assign(school.structure(classId, "C" + next(),
                school.feeType("C" + next(), "YEARLY"), "100"), student);
        put(token, school.fees() + "/student-fees/" + other,
                with(request, "amount", 100, "status", "CANCELLED", "note", "Left")).expect(200);
        post(token, school.fees() + "/payments", school.paymentBody(student, other, "1"))
                .error(409, "cancelled");
        assertThat(get(token, school.fees() + "/students/" + student).at("/dueAmount").asDouble())
                .isEqualTo(50);
        get(token, school.fees() + "/students/" + NOWHERE).expect(404);
    }

    @Test
    void receiptsAreFilteredByDate() {
        long student = school.student(classId, null);
        long fee = school.assign(school.structure(classId, "D" + next(),
                school.feeType("D" + next(), "YEARLY"), "100"), student);
        post(token, school.fees() + "/payments", with(school.paymentBody(student, fee, "10"),
                "paymentDate", today().minusDays(3).toString())).expect(201);
        String path = school.fees() + "/payments?studentId=" + student;
        assertThat(get(token, path + "&fromDate=" + today().minusDays(3) + "&toDate="
                + today().minusDays(3)).expect(200).at("/totalElements").asInt()).isEqualTo(1);
        assertThat(get(token, path + "&fromDate=" + today().minusDays(2)).at("/totalElements")
                .asInt()).isZero();
        get(token, path + "&fromDate=yesterday").expect(400);
        get(token, school.fees() + "/payments?size=1000").expect(400);
    }
}
