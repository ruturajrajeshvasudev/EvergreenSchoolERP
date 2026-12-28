#!/usr/bin/env python3
"""End-to-end check of the subjects, teachers and class teacher of each class and section.

Run after school_setup_flow.py and academic_flow.py: it uses their school (the principal
has the academic module, the teacher does not) and their college.
The backend must be running, with db/migrations up to 011_class_teacher.sql.

  python3 e2e/subject_teacher_flow.py

It adds new test teachers and subjects every time, so it can be run again and again.
Settings (environment variables): those of school_setup_flow.py.
"""
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor

import school_setup_flow as flow
import student_flow as students
from academic_flow import STATE_FILE, api, get
from school_setup_flow import Client, check, person


def main():
    if not STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py and academic_flow.py first.")
    state = json.loads(STATE_FILE.read_text())
    school_id, college_id = state["schoolId"], state["collegeId"]
    tag = str(time.time_ns() // 1_000_000)

    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    principal = Client().login("Principal", f"principal.{state['tag']}", flow.TEST_PASSWORD)
    teacher = Client().login("Teacher", f"teacher.{state['tag']}", flow.TEST_PASSWORD)

    def classes(client, school, status):
        year = next(y["id"] for y in get(client, school, "/years") if y["status"] == status)
        return {place: p["classId"] for place, p in students.placements(client, school, year).items()}

    this_year = classes(principal, school_id, "CURRENT")
    next_year = classes(principal, school_id, "UPCOMING")
    a, b, ten = (this_year[p] for p in (("Class 5", "A"), ("Class 5", "B"), ("Class 10", "A")))
    college_class = classes(root, college_id, "CURRENT")["BSc CS Semester 2", "A"]
    archived_class = classes(root, college_id, "ARCHIVED")["BSc CS Semester 1", "A"]

    def staff(name, client=principal, role=(), **extra):
        return client.ok(f"{name.title()} is added to the staff", "POST", "/api/v1/users", {
            **person(f"{name}.{tag}", name.title(), 0), "roleIds": list(role), **extra}, 201)["id"]

    asha, ravi = staff("asha", staffType="TEACHING", employeeCode="T-1"), staff("ravi")
    clerk = staff("clerk", staffType="NON_TEACHING")
    lecturer = staff("lecturer", root, [state["directorRole"]], schoolId=college_id)

    def subject(name, class_ids, teacher_id=None, **changes):
        return {"classIds": class_ids, "subjectName": name, "subjectCode": f"{name}-{tag}",
                "teacherId": teacher_id, **changes}

    def add(name, body, status=201, client=principal, school=school_id):
        return client.ok(name, "POST", api(school, "/subjects"), body, status)

    def mine(client=principal, school=school_id, path="/subjects"):
        """{(class, section, subject): the row}, only what this run added"""
        return {(s["className"], s["sectionName"], s["subjectName"]): s
                for s in get(client, school, path) if s["subjectCode"].endswith(tag)}

    teachers = lambda: {key: s["teacher"] and s["teacher"]["id"] for key, s in mine().items()}
    a_maths, b_maths, a_art = ("Class 5", "A", "Maths"), ("Class 5", "B", "Maths"), ("Class 5", "A", "Art")

    print("\n1. Teacher list")
    listed = [t["id"] for t in get(principal, school_id, "/subjects/teachers")]
    check("Teaching staff and staff without a type are listed, the clerk and the college are not",
          [i in listed for i in (asha, ravi, clerk, lecturer)], [True, True, False, False])

    print("\n2. Add subjects")
    add("Maths for 5 A and 5 B with Asha, one class sent twice", subject("Maths", [a, b, a], asha))
    add("Art for 5 A, without teacher and department", subject("Art", [a]))
    check("Each class has its own row", teachers(), {a_maths: asha, b_maths: asha, a_art: None})
    for name, body, status in (
            ("The same code in one of the classes", subject("Maths", [ten, a]), 409),
            ("A class of the college", subject("X", [a, college_class]), 404),
            ("A teacher of the college", subject("X", [a], lecturer), 404),
            ("Non-teaching staff", subject("X", [a], clerk), 404),
            ("A teacher who does not exist", subject("X", [a], 999_999_999), 404),
            ("Teacher ID 0", subject("X", [a], 0), 400),
            ("No class", subject("X", []), 400),
            ("No name", subject("X", [a], subjectName=" "), 400)):
        add(name, body, status)
    add("An archived semester", subject("X", [archived_class]), 409, root, college_id)
    add("The college adds the same code", subject("Maths", [college_class], lecturer), 201, root, college_id)
    check("The refused ones saved nothing", len(mine()), 3)

    print("\n3. Change the teacher")
    rows = mine()

    def change(name, key, teacher_id, status=200, client=principal, school=school_id, **changes):
        row = rows[key]
        return client.ok(name, "PUT", api(school, f"/subjects/{row['id']}"), {
            "subjectName": row["subjectName"], "subjectCode": row["subjectCode"],
            "teacherId": teacher_id, "status": "ACTIVE", **changes}, status)

    change("Ravi takes Maths in 5 B", b_maths, ravi)
    check("5 A keeps Asha", teachers(), {a_maths: asha, b_maths: ravi, a_art: None})
    change("The clerk is refused", b_maths, clerk, 404)
    change("The lecturer of the college is refused", b_maths, lecturer, 404)
    change("Art cannot take the code of Maths", a_art, None, 409, subjectCode=f"maths-{tag}")
    change("Art gets Asha", a_art, asha)
    change("Art loses Asha again", a_art, None)
    check("Only the wanted changes are saved", teachers(), {a_maths: asha, b_maths: ravi, a_art: None})

    print("\n4. Who can use it")
    college_row = mine(root, college_id)["BSc CS Semester 2", "A", "Maths"]["id"]
    body = {"subjectName": "X", "subjectCode": "X", "status": "ACTIVE"}
    calls = lambda school, class_id, row: [
        ("GET", api(school, "/subjects")), ("GET", api(school, "/subjects/teachers")),
        ("POST", api(school, "/subjects"), subject("X", [class_id])),
        ("PUT", api(school, f"/subjects/{row}"), body)]
    own, other = calls(school_id, a, rows[a_maths]["id"]), calls(college_id, college_class, college_row)
    check("Teacher without the module: every call is refused", [teacher.call(*c)[0] for c in own], [403] * 4)
    check("Principal in the college: every call is refused",
          [principal.call(*c)[0] for c in (*other, ("GET", api(college_id, "/subjects/mine")))], [403] * 5)
    check("Without a login: 401", [Client().call(*c)[0] for c in own], [401] * 4)
    principal.ok("A subject ID of the college under the own school is not found", "PUT",
                 api(school_id, f"/subjects/{college_row}"), body, 404)
    root.ok("A school that does not exist", "GET", api(999_999_999, "/subjects/teachers"), status=404)

    print("\n5. My subjects, without any role")
    asha_login = Client().login("Asha", f"asha.{tag}", flow.TEST_PASSWORD)
    add("Asha gets Maths next year", subject("Maths", [next_year["Class 5", "A"]], asha))
    check("Asha sees only her own subjects of this year",
          list(mine(asha_login, path="/subjects/mine")), [a_maths])
    check("Somebody who teaches nothing gets an empty list", get(principal, school_id, "/subjects/mine"), [])

    print("\n6. Class teacher")
    year = next(y["id"] for y in get(principal, school_id, "/years") if y["status"] == "CURRENT")
    first, second = f"CT {tag}", f"CT2 {tag}"

    def add_class(name, class_name, section, class_teacher, status=201):
        return principal.ok(name, "POST", api(school_id, "/classes"), {
            "academicYearId": year, "className": class_name, "sectionName": section,
            "displayOrder": 91, "sectionCapacity": 40, "classTeacherId": class_teacher}, status)

    def own_classes():
        return {(c["className"], c["sectionName"]): c for c in get(principal, school_id, "/classes")
                if c["className"] in (first, second)}

    class_teachers = lambda: {key: c["classTeacher"] and c["classTeacher"]["id"]
                              for key, c in own_classes().items()}

    def set_class_teacher(name, key, class_teacher, status=200, client=principal, school=school_id, **changes):
        return client.ok(name, "PUT", api(school, f"/classes/{own_classes()[key]['id']}"), {
            **own_classes()[key], "classTeacherId": class_teacher, **changes}, status)

    add_class("Section A with Asha", first, "A", asha)
    add_class("Section B without a class teacher", first, "B", None)
    add_class("Asha is class teacher of a second class", second, None, asha)
    for name, who, status in (("The lecturer of the college", lecturer, 404), ("The clerk", clerk, 404),
                              ("A user who does not exist", 999_999_999, 404), ("Class teacher ID 0", 0, 400)):
        add_class(f"{name} is refused", first, "C", who, status)
        set_class_teacher(f"{name} is refused in a change", (first, "B"), who, status)
    refused = add_class("A row without section is still refused", first, None, asha, 409)
    check("The message is about the sections", "section" in refused["message"], True)
    expected = {(first, "A"): asha, (first, "B"): None, (second, None): asha}
    check("Only the wanted class teachers are saved", class_teachers(), expected)
    set_class_teacher("Ravi becomes class teacher of B", (first, "B"), ravi)
    set_class_teacher("Asha is removed from the second class", (second, None), None)
    expected |= {(first, "B"): ravi, (second, None): None}
    check("The other classes keep theirs", class_teachers(), expected)
    set_class_teacher("A teacher without the module cannot change it", (first, "A"), None, 403, teacher)
    set_class_teacher("The class under the college's ID is not found", (first, "A"), None, 404, root, college_id)
    set_class_teacher("The principal cannot use the college's ID", (first, "A"), None, 403, school=college_id)
    check("Nothing changed", class_teachers(), expected)

    print("\n7. A teacher leaves")
    principal.ok("Asha is blocked", "PATCH", f"/api/v1/users/{asha}/block")
    check("Asha is still shown, as not active", mine()[a_maths]["teacher"],
          {"id": asha, "employeeCode": "T-1", "firstName": "Asha", "lastName": "Test", "active": False})
    change("The name can still be corrected", a_maths, asha, department="Science")
    change("Asha cannot get another subject", a_art, asha, 404)
    change("Ravi takes over", a_maths, ravi)
    check("Asha is still shown as class teacher, as not active", own_classes()[first, "A"]["classTeacher"],
          {"id": asha, "employeeCode": "T-1", "firstName": "Asha", "lastName": "Test", "active": False})
    set_class_teacher("The room can still be corrected", (first, "A"), asha, room="Room 9")
    refused = set_class_teacher("Asha cannot get another class", (second, None), asha, 404)
    check("The message is about the teacher", "teacher" in refused["message"], True)
    refused = set_class_teacher("Removing the section name is refused", (first, "A"), asha, 409, sectionName=None)
    check("The message is about the sections", "section" in refused["message"], True)
    set_class_teacher("Ravi takes over the class", (first, "A"), ravi)
    check("Ravi has both sections", class_teachers(), expected | {(first, "A"): ravi})
    for c in own_classes().values():
        principal.call("PUT", api(school_id, f"/classes/{c['id']}"), {**c, "status": "INACTIVE"})
    principal.ok("Art becomes inactive", "PUT", api(school_id, f"/subjects/{rows[a_art]['id']}"),
                 {"subjectName": "Art", "subjectCode": f"Art-{tag}", "status": "INACTIVE"})
    check("The list shows it as inactive", mine()[a_art]["status"], "INACTIVE")

    print("\n8. Set only the teacher, and the subjects of one teacher")
    maya = staff("maya", staffType="TEACHING")

    def assign(name, row_id, teacher_id, status=200, client=principal, school=school_id, path="subjects"):
        end = "teacher" if path == "subjects" else "class-teacher"
        return client.ok(name, "PATCH", api(school, f"/{path}/{row_id}/{end}"), {"teacherId": teacher_id}, status)

    def taught_by(teacher_id, client=principal, school=school_id):
        return [(s["className"], s["sectionName"], s["subjectName"])
                for s in get(client, school, f"/subjects/teachers/{teacher_id}")]

    check("Maya teaches nothing yet", taught_by(maya), [])
    before = mine()
    maths_a, maths_b, art = (rows[key]["id"] for key in (a_maths, b_maths, a_art))
    assign("Maya gets Maths in 5 B", maths_b, maya)
    assign("The same again changes nothing", maths_b, maya)
    assign("Maya takes over Maths in 5 A", maths_a, maya)
    check("Only the teacher changed", {k: {**s, "teacher": None} for k, s in mine().items()},
          {k: {**s, "teacher": None} for k, s in before.items()})
    check("Both are in the list of Maya", taught_by(maya), [a_maths, b_maths])
    check("Ravi lost them", taught_by(ravi), [])
    add("Maya gets Maths next year", subject("Next", [next_year["Class 5", "A"]], maya))
    check("Next year is not in the list", taught_by(maya), [a_maths, b_maths])
    check("Asha is blocked and teaches nothing this year", taught_by(asha), [])

    add_class("A class without a class teacher", first, "D", None)
    class_d, inactive = own_classes()[first, "D"], own_classes()[first, "A"]["id"]
    assign("Maya becomes class teacher", class_d["id"], maya, path="classes")
    now = own_classes()[first, "D"]
    check("Only the class teacher changed", (now["classTeacher"]["id"], {**now, "classTeacher": None}), (maya, class_d))
    assign("Ravi takes over", class_d["id"], ravi, path="classes")
    college_subject = mine(root, college_id)["BSc CS Semester 2", "A", "Maths"]["id"]
    for path, own_id, college_id_there, inactive_id in (
            ("subjects", maths_a, college_subject, art), ("classes", class_d["id"], college_class, inactive)):
        for name, row_id, who, status in (
                ("The lecturer of the college", own_id, lecturer, 404), ("The clerk", own_id, clerk, 404),
                ("Blocked Asha", own_id, asha, 404), ("Nobody", own_id, None, 400), ("Teacher ID 0", own_id, 0, 400),
                ("A row of the college", college_id_there, maya, 404), ("A row that does not exist", 999_999_999, maya, 404),
                ("An inactive row", inactive_id, maya, 409)):
            assign(f"{path}: {name} is refused", row_id, who, status, path=path)
        assign(f"{path}: a teacher without the module is refused", own_id, maya, 403, teacher, path=path)
        assign(f"{path}: without a login", own_id, maya, 401, Client(), path=path)
        assign(f"{path}: the principal in the college", college_id_there, lecturer, 403, school=college_id, path=path)
    assign("An archived class", archived_class, lecturer, 409, root, college_id, "classes")
    check("The refused ones changed nothing", (taught_by(maya), own_classes()[first, "D"]["classTeacher"]["id"]),
          ([a_maths, b_maths], ravi))
    one = api(school_id, f"/subjects/teachers/{maya}")
    check("Subjects of a teacher: no module, no login, other school",
          [teacher.call("GET", one)[0], Client().call("GET", one)[0],
           principal.call("GET", api(college_id, f"/subjects/teachers/{lecturer}"))[0]], [403, 401, 403])
    for name, who, status in (("The lecturer of the college", lecturer, 404), ("Nobody", 999_999_999, 404), ("ID 0", 0, 400)):
        principal.ok(f"Subjects of a teacher: {name}", "GET", api(school_id, f"/subjects/teachers/{who}"), status=status)
    with ThreadPoolExecutor(10) as pool:
        both = list(pool.map(lambda n: principal.call("PATCH", api(school_id, f"/subjects/{maths_a}/teacher"),
                                                      {"teacherId": (maya, ravi)[n % 2]})[0], range(20)))
    check("20 changes of one subject at once all work", both, [200] * 20)
    principal.call("PUT", api(school_id, f"/classes/{class_d['id']}"), {**class_d, "status": "INACTIVE"})

    print("\n9. Many requests at once")
    with ThreadPoolExecutor(10) as pool:
        same = list(pool.map(lambda _: principal.call(
            "POST", api(school_id, "/subjects"), subject("Race", [a, b, ten]))[0], range(20)))
        different = list(pool.map(lambda n: principal.call(
            "POST", api(school_id, "/subjects"), subject(f"R{n}", [ten, b, a], ravi))[0], range(20)))
        sections = list(pool.map(lambda n: principal.call("POST", api(school_id, "/classes"), {
            "academicYearId": year, "className": f"Race {tag}", "sectionName": f"S{n}",
            "displayOrder": 90, "sectionCapacity": 40})[0], range(20)))
    check("The same subject is saved once", sorted(same), [201] + [409] * 19)
    check("Different subjects are all saved", different, [201] * 20)
    check("20 sections of a new class are all saved", sections, [201] * 20)
    for c in get(principal, school_id, "/classes"):
        if c["className"] == f"Race {tag}":
            principal.call("PUT", api(school_id, f"/classes/{c['id']}"), {**c, "status": "INACTIVE"})

    print(f"\nAll {flow.passed} checks passed.")


if __name__ == "__main__":
    main()
