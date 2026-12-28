#!/usr/bin/env python3
"""End-to-end check of fee types, fee structures, bulk assignment and payments.

Run after school_setup_flow.py and academic_flow.py: it uses their school (principal and
accountant have the fee module, the teacher does not) and their college.
The backend must be running, with db/migrations up to 011_class_teacher.sql.

  python3 e2e/fee_flow.py

It adds new test fees and students every time, so it can be run again and again.
Settings (environment variables): those of school_setup_flow.py.
"""
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

import school_setup_flow as flow
import student_flow as students
from academic_flow import STATE_FILE, api
from school_setup_flow import Client, check


def path(school_id, rest=""):
    return f"/api/v1/fees/school/{school_id}{rest}"


def fee(type_id, amount, due="2026-06-30"):
    return {"feeTypeId": type_id, "amount": amount, "dueDate": due}


def main():
    if not STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py and academic_flow.py first.")
    state = json.loads(STATE_FILE.read_text())
    school_id, college_id = state["schoolId"], state["collegeId"]
    tag = str(time.time_ns() // 1_000_000)

    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    principal = Client().login("Principal", f"principal.{state['tag']}", flow.TEST_PASSWORD)
    accountant = Client().login("Accountant", f"accountant.{state['tag']}", flow.TEST_PASSWORD)
    teacher = Client().login("Teacher", f"teacher.{state['tag']}", flow.TEST_PASSWORD)

    years = {y["status"]: y["id"] for y in root.call("GET", api(school_id, "/years"))[1]}
    college_years = {y["status"]: y["id"] for y in root.call("GET", api(college_id, "/years"))[1]}
    year = years["CURRENT"]
    this_year = students.placements(root, school_id, year)
    next_year = students.placements(root, school_id, years["UPCOMING"])
    semester = students.placements(root, college_id, college_years["CURRENT"])
    old_semester = students.placements(root, college_id, college_years["ARCHIVED"])
    class_5, class_5b, class_10 = (this_year[place]["classId"] for place in (
        ("Class 5", "A"), ("Class 5", "B"), ("Class 10", "A")))

    def register(number, placement, client=principal, school=school_id):
        return client.ok(f"A student is registered ({number})", "POST", students.path(school),
                         students.student(f"FEE-{tag}-{number}", f"Fee{number}", placement), 201)["id"]

    one, two, three = (register(n, this_year["Class 5", "A"]) for n in (1, 2, 3))
    in_10 = register(4, this_year["Class 10", "A"])
    college_student = register(5, semester["BSc CS Semester 2", "A"], root, college_id)

    print("\n1. Fee types")
    names = [f"{name} {tag}" for name in ("Tuition", "Maintenance", "Activity", "Transport")]
    for name in names:
        accountant.ok(f"Accountant adds {name}", "POST", path(school_id, "/types"),
                      {"feeName": f"  {name} ", "chargeFrequency": "YEARLY"}, 201)
    types = {t["feeName"]: t["id"] for t in accountant.call("GET", path(school_id, "/types"))[1]}
    tuition, maintenance, activity, transport = (types[name] for name in names)
    accountant.ok("The same name again is refused", "POST", path(school_id, "/types"),
                  {"feeName": names[0].lower(), "chargeFrequency": "YEARLY"}, 409)
    accountant.ok("An unknown frequency is refused", "POST", path(school_id, "/types"),
                  {"feeName": "X", "chargeFrequency": "WEEKLY"}, 400)
    root.ok("A school that does not exist", "POST", path(999_999_999, "/types"),
            {"feeName": "X", "chargeFrequency": "YEARLY"}, 404)
    root.ok("IT admin adds a fee to the college", "POST", path(college_id, "/types"),
            {"feeName": f"Tuition {tag}", "chargeFrequency": "YEARLY"}, 201)
    college_type = next(t["id"] for t in root.call("GET", path(college_id, "/types"))[1]
                        if t["feeName"] == f"Tuition {tag}")

    print("\n2. Fee structures")
    main_name = f"Class fees {tag}"
    body = {"classIds": [class_5, class_5b, class_10], "structureName": main_name,
            "fees": [fee(tuition, 32000), fee(maintenance, 8000), fee(activity, 5000.50, "2026-07-31")]}
    accountant.ok("Accountant sets the same fees for Class 5 A, 5 B and 10 A", "POST",
                  path(school_id, "/structures"), body, 201)

    def structures(client=accountant, school=school_id, query=""):
        return {(c["className"], c["sectionName"], s["structureName"]): s
                for c in client.call("GET", path(school, "/structures" + query))[1]
                for s in c["structures"]}

    structure = structures()["Class 5", "A", main_name]
    check("The total is the sum of the fees", structure["totalAmount"], 45000.5)
    check("The fees are shown with amount and due date",
          [(f["feeTypeId"], f["amount"], f["dueDate"]) for f in structure["fees"]],
          [(tuition, 32000, "2026-06-30"), (maintenance, 8000, "2026-06-30"),
           (activity, 5000.5, "2026-07-31")])
    new = lambda **changes: {**body, "structureName": f"Refused {tag}", **changes}
    for name, wrong, status in (
            ("The same name for the class again", {**body, "classIds": [class_5]}, 409),
            ("A class of the college", new(classIds=[class_5, semester["BSc CS Semester 2", "A"]["classId"]]), 404),
            ("A fee of the college", new(fees=[fee(tuition, 1), fee(college_type, 1)]), 404),
            ("The same fee twice", new(fees=[fee(tuition, 1), fee(tuition, 2)]), 400),
            ("Amount 0", new(fees=[fee(tuition, 0)]), 400),
            ("Three decimals", new(fees=[fee(tuition, 1.005)]), 400),
            ("No due date", new(fees=[fee(tuition, 1, None)]), 400),
            ("No fees", new(fees=[]), 400),
            ("No class", new(classIds=[]), 400)):
        accountant.ok(name, "POST", path(school_id, "/structures"), wrong, status)
    root.ok("A class of an archived semester", "POST", path(college_id, "/structures"),
            new(classIds=[old_semester["BSc CS Semester 1", "A"]["classId"]],
                fees=[fee(college_type, 1)]), 409)
    check("The refused ones saved nothing",
          [key for key in structures() if key[2] == f"Refused {tag}"], [])

    print("\n3. Eligible students and bulk assignment")
    this = path(school_id, f"/structures/{structure['id']}/students")
    mine = (one, two, three)

    def statuses():
        return {s["studentId"]: s["assignmentStatus"]
                for s in accountant.call("GET", this)[1] if s["studentId"] in (*mine, in_10)}

    check("Only the students of the class are listed, nobody has the fees yet",
          statuses(), dict.fromkeys(mine, "NOT_ASSIGNED"))

    def assign(name, ids, status=200, client=accountant, school=school_id, **changes):
        return client.ok(name, "POST", path(school, "/assignments"), {
            "studentIds": ids, "academicYearId": year, "feeStructureId": structure["id"], **changes}, status)

    counts = lambda answer: (answer["totalSelected"], answer["successfullyAssigned"],
                             answer["alreadyAssigned"])
    check("One of one is assigned", counts(assign("Accountant assigns one student", [one])), (1, 1, 0))
    check("The rest is assigned, the first one is not charged again",
          counts(assign("Accountant selects all, one of them twice", [one, two, three, three])), (3, 2, 1))
    check("Nobody is charged again", counts(assign("The same request again", list(mine))), (3, 0, 3))
    check("The list shows it", statuses(), dict.fromkeys(mine, "ASSIGNED"))
    account = lambda student: accountant.call("GET", path(school_id, f"/students/{student}"))[1]
    check("Each fee is there once", [(f["feeTypeId"], f["amount"], f["chargePeriod"]) for f in account(one)["fees"]],
          [(tuition, 32000, "2026-27"), (maintenance, 8000, "2026-27"), (activity, 5000.5, "2026-27")])

    extra = register(6, this_year["Class 5", "A"])
    in_5b = register(7, this_year["Class 5", "B"])
    for name, ids, changes, status in (
            ("A student of another class", [extra, in_10], {}, 400),
            ("A student of Class 5 B", [extra, in_5b], {}, 400),
            ("A student of the college", [extra, college_student], {}, 400),
            ("Another academic year", [extra], {"academicYearId": years["UPCOMING"]}, 400),
            ("A structure that does not exist", [extra], {"feeStructureId": 999_999_999}, 404),
            ("Nobody selected", [], {}, 400),
            ("More than 2000 students", list(range(1, 2002)), {}, 400)):
        assign(name, ids, status, **changes)
    check("A refused request assigns nobody", account(extra)["fees"], [])
    principal.ok("The student leaves the school", "PATCH", students.path(school_id, f"/{extra}/status"),
                 {"status": "TRANSFERRED"})
    assign("A student who left", [one, extra], 400)
    check("Registration alone never charges", account(in_10)["fees"], [])

    print("\n4. The same students in 8 requests at once")
    many = [register(f"R{n}", this_year["Class 5", "A"]) for n in range(6)]
    request = {"studentIds": many, "academicYearId": year, "feeStructureId": structure["id"]}
    with ThreadPoolExecutor(8) as pool:
        answers = list(pool.map(lambda _: accountant.call(
            "POST", path(school_id, "/assignments"), request), range(8)))
    check("All are answered", {status for status, _ in answers}, {200})
    check("Each student is counted as assigned once",
          sorted(answer["successfullyAssigned"] for _, answer in answers), [0] * 7 + [6])
    check("Each student has the three fees once", {len(account(s)["fees"]) for s in many}, {3})

    print("\n5. An optional fee, and changed amounts")
    accountant.ok("A second structure for transport", "POST", path(school_id, "/structures"),
                  {"classIds": [class_5], "structureName": f"Transport {tag}", "fees": [fee(transport, 9000)]}, 201)
    transport_id = structures()["Class 5", "A", f"Transport {tag}"]["id"]
    assign("Only one student gets it", [two], feeStructureId=transport_id)
    check("The others do not", [account(s)["totalAmount"] for s in mine], [45000.5, 54000.5, 45000.5])

    fees = lambda student: {f["feeTypeId"]: f for f in account(student)["fees"]}
    pay = lambda student, items, **changes: {
        "studentId": student, "paymentDate": date.today().isoformat(), "paymentMode": "UPI",
        "referenceNumber": "4172059", "items": items, **changes}
    item = lambda fee_id, amount: {"studentFeeId": fee_id, "amount": amount}
    payments = path(school_id, "/payments")
    accountant.ok("The third student pays a part of the tuition", "POST", payments,
                  pay(three, [item(fees(three)[tuition]["id"], 100)]), 201)
    concession = path(school_id, f"/student-fees/{fees(two)[tuition]['id']}")
    change = {"amount": 30000, "dueDate": "2026-06-30", "status": "ACTIVE"}
    accountant.ok("A concession without a reason is refused", "PUT", concession, change, 400)
    accountant.ok("A concession with a reason", "PUT", concession, {**change, "note": "Sibling"})

    update = {"structureName": main_name, "status": "ACTIVE",
              "fees": [fee(tuition, 33000), fee(maintenance, 8000)]}
    structure_path = path(school_id, f"/structures/{structure['id']}")
    accountant.ok("New tuition, and the activity fee is taken out", "PUT", structure_path, update)
    check("The structure is changed", structures()["Class 5", "A", main_name]["totalAmount"], 41000)
    check("Class 10 keeps its own", structures()["Class 10", "A", main_name]["totalAmount"], 45000.5)
    check("Students already charged keep their amount",
          [fees(s)[tuition]["amount"] for s in mine], [32000, 30000, 32000])
    accountant.ok("The same with updateUnpaid", "PUT", structure_path, {**update, "updateUnpaid": True})
    check("Only the one without payment and without concession changes",
          [fees(s)[tuition]["amount"] for s in mine], [33000, 30000, 32000])
    accountant.ok("A fee that is in use cannot become inactive", "PUT", path(school_id, f"/types/{tuition}"),
                  {"feeName": names[0], "chargeFrequency": "YEARLY", "status": "INACTIVE"}, 409)
    accountant.ok("A fee that was charged keeps its frequency", "PUT", path(school_id, f"/types/{tuition}"),
                  {"feeName": names[0], "chargeFrequency": "SEMESTER", "status": "ACTIVE"}, 409)
    accountant.ok("The structure becomes inactive", "PUT", structure_path, {**update, "status": "INACTIVE"})
    assign("An inactive structure cannot be assigned", [one], 409)
    accountant.ok("And active again, with the activity fee", "PUT", structure_path,
                  {**update, "fees": body["fees"]})

    print("\n6. Payments")
    mine_1 = fees(one)
    t, m, a = (mine_1[key]["id"] for key in (tuition, maintenance, activity))
    first = accountant.ok("One payment for two fees", "POST", payments,
                          pay(one, [item(t, 20000), item(m, 8000)]), 201)
    check("The receipt has the total", first["amount"], 28000)
    second = accountant.ok("A second payment", "POST", payments, pay(one, [item(t, 12999.99)]), 201)
    check("The next receipt number", second["receiptNumber"], first["receiptNumber"] + 1)
    tomorrow = (date.today() + timedelta(days=1)).isoformat()
    other = fees(two)[maintenance]["id"]
    for name, wrong, status in (
            ("More than the balance", pay(one, [item(a, 1), item(t, 0.02)]), 409),
            ("A fee of another student", pay(one, [item(a, 1), item(other, 1)]), 404),
            ("The same fee twice", pay(one, [item(a, 1), item(a, 1)]), 400),
            ("A negative amount", pay(one, [item(a, -5)]), 400),
            ("A date in the future", pay(one, [item(a, 1)], paymentDate=tomorrow), 400),
            ("An unknown payment mode", pay(one, [item(a, 1)], paymentMode="GOLD"), 400)):
        accountant.ok(name, "POST", payments, wrong, status)
    now = account(one)
    check("Total, paid and due", (now["totalAmount"], now["paidAmount"], now["dueAmount"]),
          (46000.5, 40999.99, 5000.51))
    check("Payments are shown with the year they were paid in",
          [(p["studentFeeId"], p["amount"], p["yearName"]) for p in now["payments"]][0],
          (t, 12999.99, "2026-2027"))
    fee_path = lambda fee_id: path(school_id, f"/student-fees/{fee_id}")
    less = {"amount": 100, "dueDate": "2026-06-30", "status": "ACTIVE", "note": "x"}
    accountant.ok("Less than already paid is refused", "PUT", fee_path(t), less, 409)
    accountant.ok("A paid fee cannot be cancelled", "PUT", fee_path(m),
                  {**less, "amount": 8000, "status": "CANCELLED"}, 409)
    accountant.ok("An unpaid one can", "PUT", fee_path(a), {**less, "amount": 5000.5, "status": "CANCELLED"})
    check("It is not owed any more", account(one)["dueAmount"], 0.01)
    accountant.ok("A cancelled fee cannot be paid", "POST", payments, pay(one, [item(a, 1)]), 409)
    check("And it is not charged again", counts(assign("Assign again", [one])), (1, 0, 1))
    with ThreadPoolExecutor(6) as pool:
        balance = pay(two, [item(other, 5000)])
        paid = list(pool.map(lambda _: accountant.call("POST", payments, balance)[0], range(6)))
    check("6 payments of 5000 at once for 8000: only one is taken", sorted(paid), [201] + [409] * 5)
    receipts = accountant.ok("The receipts of a student", "GET", payments + f"?studentId={one}")["content"]
    check("One line per receipt, the newest first", [(r["receiptNumber"], r["amount"]) for r in receipts],
          [(second["receiptNumber"], 12999.99), (first["receiptNumber"], 28000)])
    check("A receipt names its fees", receipts[1]["feeNames"], f"{names[1]}, {names[0]}")
    check("Receipts of tomorrow: none", accountant.call(
        "GET", payments + f"?studentId={one}&fromDate={tomorrow}")[1]["totalElements"], 0)

    print("\n7. Dues list")
    dues = lambda query: {s["studentId"]: (s["totalAmount"], s["paidAmount"], s["dueAmount"], s["previousDues"])
                          for s in accountant.call("GET", path(school_id, f"/students?{query}"))[1]["content"]}
    check("Totals of one student", dues(f"search=FEE-{tag}-1")[one], (41000, 40999.99, 0.01, 0))
    check("Only with dues: nobody without fees", in_10 in dues(f"search=FEE-{tag}&onlyDue=true&size=100"), False)
    check("Without the filter everybody", in_10 in dues(f"search=FEE-{tag}&size=100"), True)

    print("\n8. Who can use it")
    calls = lambda school, structure_id, student, student_fee: (
        ("GET", path(school, "/types")),
        ("POST", path(school, "/types"), {"feeName": "X", "chargeFrequency": "YEARLY"}),
        ("PUT", path(school, f"/types/{tuition}"),
         {"feeName": "X", "chargeFrequency": "YEARLY", "status": "ACTIVE"}),
        ("GET", path(school, "/structures")),
        ("POST", path(school, "/structures"), body),
        ("PUT", path(school, f"/structures/{structure_id}"), update),
        ("GET", path(school, f"/structures/{structure_id}/students")),
        ("POST", path(school, "/assignments"),
         {"studentIds": [student], "academicYearId": year, "feeStructureId": structure_id}),
        ("GET", path(school, "/students")),
        ("GET", path(school, f"/students/{student}")),
        ("PUT", path(school, f"/student-fees/{student_fee}"), less),
        ("POST", path(school, "/payments"), pay(student, [item(student_fee, 1)])),
        ("GET", path(school, "/payments")))
    for who, client, school, status in (
            ("Teacher, without the module", teacher, school_id, 403),
            ("Principal, in the college", principal, college_id, 403),
            ("Without a login", Client(), school_id, 401)):
        check(f"{who}: all 13 calls answer {status}",
              [client.call(*call)[0] for call in calls(school, structure["id"], one, t)], [status] * 13)
    under_college = calls(college_id, structure["id"], one, t)
    check("IDs of the school under the college are not found",
          [root.call(*under_college[number])[0] for number in (2, 4, 5, 6, 7, 9, 10, 11)], [404] * 8)

    print(f"\nAll {flow.passed} checks passed.")


if __name__ == "__main__":
    main()
