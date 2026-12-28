#!/usr/bin/env python3
"""End-to-end check of student registration.

Run after school_setup_flow.py and academic_flow.py: it uses their school (principal
and teacher have the student module) and their college (its director does not have it).
The backend must be running, with db/migrations up to 011_class_teacher.sql.

  python3 e2e/student_flow.py

It registers new test students every time, so it can be run again and again.
Settings (environment variables): those of school_setup_flow.py.
"""
import json
import sys
import time

import school_setup_flow as flow
from academic_flow import STATE_FILE, api
from school_setup_flow import Client, check


def path(school_id, rest=""):
    return f"/api/v1/students/school/{school_id}{rest}"


def guardian(name, relationship, primary, **extra):
    return {"guardianName": name, "relationship": relationship, "mobile": "9876500001",
            "isPrimaryContact": primary, **extra}


def student(number, first_name, placement, **changes):
    return {"admissionNumber": number, "admissionDate": "2026-04-01",
            "firstName": first_name, "middleName": "Suresh", "lastName": "Patil",
            "gender": "FEMALE", "dateOfBirth": "2015-06-12", "bloodGroup": "B_POSITIVE",
            "address": "12 MG Road, Pune", "previousSchoolName": "Sunrise School",
            "guardians": [guardian("Suresh Patil", "FATHER", True, occupation="Engineer"),
                          guardian("Meena Patil", "MOTHER", False)],
            "academicMapping": placement, **changes}


def placements(client, school_id, year_id):
    """{(class name, section name): the academicMapping to send}"""
    _, options = client.call("GET", api(school_id, f"/options?yearId={year_id}"))
    return {(c["className"], c["sectionName"]): {"academicYearId": year_id, "classId": c["id"]}
            for c in options["classes"]}


def main():
    if not STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py and academic_flow.py first.")
    state = json.loads(STATE_FILE.read_text())
    school_id, college_id = state["schoolId"], state["collegeId"]
    tag = str(int(time.time()))

    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    principal = Client().login("Principal", f"principal.{state['tag']}", flow.TEST_PASSWORD)
    teacher = Client().login("Teacher", f"teacher.{state['tag']}", flow.TEST_PASSWORD)
    director = Client().login("Director", f"director.{state['collegeTag']}", flow.TEST_PASSWORD)

    years = {y["status"]: y["id"] for y in principal.call("GET", api(school_id, "/years"))[1]}
    college_years = {y["status"]: y["id"] for y in root.call("GET", api(college_id, "/years"))[1]}
    this_year = placements(principal, school_id, years["CURRENT"])
    next_year = placements(principal, school_id, years["UPCOMING"])
    semester = placements(root, college_id, college_years["CURRENT"])
    old_semester = placements(root, college_id, college_years["ARCHIVED"])
    in_5a = {**this_year["Class 5", "A"], "rollNumber": f"A{tag}"}
    in_5b = this_year["Class 5", "B"]
    count = lambda: root.call("GET", path(school_id))[1]["totalElements"]

    print("\n1. Registration")
    before = count()
    body = student(f"ADM-{tag}-1", "  Asha ", in_5a)
    created = principal.ok("Principal registers a student", "POST", path(school_id), body, 201)
    student_id = created["id"]
    one = path(school_id, f"/{student_id}")
    details = principal.ok("Principal opens the student", "GET", one)
    check("A new student is ACTIVE", details["status"], "ACTIVE")
    check("The name is saved without extra spaces", details["firstName"], "Asha")
    check("Both guardians are saved, the primary contact first",
          [(g["guardianName"], g["isPrimaryContact"]) for g in details["guardians"]],
          [("Suresh Patil", True), ("Meena Patil", False)])
    check("The class is saved",
          [(m["className"], m["sectionName"], m["rollNumber"], m["status"])
           for m in details["academicMappings"]], [("Class 5", "A", f"A{tag}", "ACTIVE")])

    print("\n2. What is refused, and then saves nothing at all")
    new = lambda placement=in_5b, **changes: student(f"ADM-{tag}-X", "Refused", placement, **changes)
    for name, body, status in (
            ("The same admission number again", student(f"adm-{tag}-1", "Copy", in_5b), 409),
            ("A roll number that is taken", new(in_5a), 409),
            ("A class of the college", new(semester["BSc CS Semester 2", "A"]), 404),
            ("The year of the college", new({**in_5b, "academicYearId": college_years["CURRENT"]}), 404),
            ("A class of another year", new({**in_5b, "classId": next_year["Class 5", "A"]["classId"]}), 404),
            ("No guardian", new(guardians=[]), 400),
            ("No primary contact", new(guardians=[guardian("A", "FATHER", False)]), 400),
            ("Two primary contacts", new(guardians=[guardian("A", "FATHER", True), guardian("B", "MOTHER", True)]), 400),
            ("A guardian without a mobile number", new(guardians=[guardian("A", "FATHER", True, mobile="")]), 400),
            ("No class", new(None), 400),
            ("An unknown blood group", new(bloodGroup="C"), 400),
            ("A date of birth in the future", new(dateOfBirth="2099-01-01"), 400),
            ("Admission before birth", new(admissionDate="2014-01-01"), 400)):
        principal.ok(name, "POST", path(school_id), body, status)
    root.ok("An archived semester", "POST", path(college_id),
            new(old_semester["BSc CS Semester 1", "A"]), 409)
    root.ok("A school that does not exist", "POST", path(999_999_999), new(), 404)
    check("Only the first student was saved", count(), before + 1)

    print("\n3. Who can use it")
    college_student = root.ok("IT admin registers a student in the college", "POST", path(college_id),
                              student(f"ADM-{tag}-1", "Kiran", semester["BSc CS Semester 2", "A"]), 201)["id"]
    teacher.ok("Teacher has the module and opens the student", "GET", one)
    status = {"status": "INACTIVE"}
    for who, client, school in (("Principal, in the college", principal, college_id),
                                ("Director, without the module", director, college_id)):
        check(f"{who}: every call is refused", [client.call(*call)[0] for call in (
            ("GET", path(school)), ("POST", path(school), new()),
            ("GET", path(school, f"/{college_student}")),
            ("PUT", path(school, f"/{college_student}"), new()),
            ("PATCH", path(school, f"/{college_student}/status"), status))], [403] * 5)
    foreign = path(school_id, f"/{college_student}")
    check("A student ID of the college under the own school is not found",
          [principal.call(*call)[0] for call in (
              ("GET", foreign), ("PUT", foreign, new()), ("PATCH", foreign + "/status", status))],
          [404] * 3)
    check("Without a login: 401", Client().call("GET", path(school_id))[0], 401)

    print("\n4. Update")
    ids = [g["id"] for g in details["guardians"]]
    profile = {key: value for key, value in student(f"ADM-{tag}-1", "Aasha", None).items()
               if key not in ("guardians", "academicMapping")}
    principal.ok("Only the details", "PUT", one, {**profile, "bloodGroup": None})
    after = principal.call("GET", one)[1]
    check("Guardians and class stay as they were",
          (after["firstName"], after["bloodGroup"], after["guardians"], after["academicMappings"]),
          ("Aasha", None, details["guardians"], details["academicMappings"]))
    principal.ok("Mother becomes the primary contact, father is replaced by an uncle", "PUT", one,
                 {**profile, "guardians": [guardian("Meena S Patil", "MOTHER", True, id=ids[1]),
                                           guardian("Vijay Patil", "RELATIVE", False)]})
    after = principal.call("GET", one)[1]["guardians"]
    check("The guardians are the ones sent", [(g["guardianName"], g["isPrimaryContact"]) for g in after],
          [("Meena S Patil", True), ("Vijay Patil", False)])
    check("The mother kept her ID", after[0]["id"], ids[1])
    college_guardian = root.call("GET", path(college_id, f"/{college_student}"))[1]["guardians"][0]
    for name, guardian_id in (("A guardian of another student", college_guardian["id"]),
                              ("A guardian who was removed", ids[0])):
        principal.ok(f"{name} is refused", "PUT", one, {
            **profile, "firstName": "Wrong", "guardians": [guardian("X", "OTHER", True, id=guardian_id)]}, 400)
    check("The refused updates changed nothing",
          (principal.call("GET", one)[1]["firstName"], principal.call("GET", one)[1]["guardians"]),
          ("Aasha", after))
    check("The guardian in the college is unchanged", college_guardian,
          root.call("GET", path(college_id, f"/{college_student}"))[1]["guardians"][0])
    principal.ok("isPrimaryContact can be left out for the others", "PUT", one, {
        **profile, "guardians": [guardian("Meena S Patil", "MOTHER", True, id=ids[1]),
                                 {"guardianName": "Vijay Patil", "relationship": "RELATIVE",
                                  "mobile": "9876500002"}]})
    principal.ok("Move to section B", "PUT", one, {**profile, "academicMapping": in_5b})
    principal.ok("Add to the next year", "PUT", one,
                 {**profile, "academicMapping": next_year["Class 10", "A"]})
    check("Both years are shown, the newest first",
          [(m["yearStatus"], m["className"], m["sectionName"])
           for m in principal.call("GET", one)[1]["academicMappings"]],
          [("UPCOMING", "Class 10", "A"), ("CURRENT", "Class 5", "B")])
    second = principal.ok("Principal registers a second student", "POST", path(school_id),
                          student(f"ADM-{tag}-2", "Rohan 100%", in_5a), 201)["id"]
    principal.ok("The admission number of the second student is refused", "PUT", one,
                 {**profile, "admissionNumber": f"ADM-{tag}-2"}, 409)
    principal.ok("The roll number of the second student is refused", "PUT", one,
                 {**profile, "academicMapping": in_5a}, 409)

    print("\n5. Status")
    principal.ok("Principal marks the student as transferred", "PATCH", one + "/status",
                 {"status": "TRANSFERRED"})
    check("The status is saved", principal.call("GET", one)[1]["status"], "TRANSFERRED")
    principal.ok("An unknown status is refused", "PATCH", one + "/status", {"status": "GONE"}, 400)

    print("\n6. List")
    found = lambda query: [s["id"] for s in principal.call("GET", path(school_id, f"?{query}"))[1]["content"]]
    check("Newest first", found("size=2"), [second, student_id])
    check("Page by page", found("size=1&page=1"), [student_id])
    check("By admission number", found(f"search=adm-{tag}"), [second, student_id])
    check("By full name", found(f"search=aasha%20suresh%20patil&size=1"), [student_id])
    check("% is a normal character", found("search=100%25&size=1"), [second])
    check("By status", found(f"search={tag}&status=ACTIVE"), [second])
    check("By class", found(f"classId={in_5a['classId']}&search={tag}"), [second])
    check("By year", found(f"yearId={years['UPCOMING']}&search={tag}"), [student_id])
    row = principal.call("GET", path(school_id, "?size=1"))[1]["content"][0]
    check("A line shows the class and the primary contact",
          (row["className"], row["sectionName"], row["guardianName"]), ("Class 5", "A", "Suresh Patil"))
    check("The year of the college finds nobody", found(f"yearId={college_years['CURRENT']}"), [])
    principal.ok("A page of 101 is refused", "GET", path(school_id, "?size=101"), status=400)

    print(f"\nAll {flow.passed} checks passed.")


if __name__ == "__main__":
    main()
