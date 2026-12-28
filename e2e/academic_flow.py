#!/usr/bin/env python3
"""End-to-end check of academic years, classes with their sections, and subjects
with their teachers.

Run after school_setup_flow.py: it uses that school, its principal and teacher.
The backend must be running, with db/migrations up to 011_class_teacher.sql.

  python3 e2e/academic_flow.py start      Registers a test college, then prints the
                                          INSERT that gives both the module.
  (run that INSERT in MySQL yourself: there is no API for it on purpose)
  python3 e2e/academic_flow.py continue   Everything after that.

Academic years have no API either, so "continue" adds them to the two test schools
with prepare_academic_year and switch_academic_year, through the mysql command.

To repeat it, run school_setup_flow.py again first, for a new school.

Settings (environment variables): those of school_setup_flow.py, and MYSQL_BIN,
MYSQL_PORT, MYSQL_DATABASE, MYSQL_PASSWORD (default: the one in application.properties).
"""
import json
import os
import re
import subprocess
import sys
import time
from datetime import date, timedelta
from pathlib import Path

import school_setup_flow as flow
from school_setup_flow import Client, check, create_role, person

PROJECT = Path(__file__).resolve().parent.parent
STATE_FILE = PROJECT / "target" / "e2e-academic-state.json"

SCHOOL_YEAR, NEXT_SCHOOL_YEAR = "2026-2027", "2027-2028"
ODD, EVEN = "2026-27 Odd Semester", "2026-27 Even Semester"


def database_password():
    if "MYSQL_PASSWORD" in os.environ:
        return os.environ["MYSQL_PASSWORD"]
    text = (PROJECT / "local.properties").read_text()
    return re.search(r"^DB_PASSWORD=(.*)$", text, re.M).group(1).strip()


def call_procedure(name, sql):
    result = subprocess.run(
        [os.environ.get("MYSQL_BIN", "/usr/local/mysql/bin/mysql"), "--no-defaults",
         "-h127.0.0.1", "-P" + os.environ.get("MYSQL_PORT", "3306"), "-uroot",
         os.environ.get("MYSQL_DATABASE", "evergreen_school"), "-e", sql],
        env={**os.environ, "MYSQL_PWD": database_password()}, capture_output=True, text=True)
    check(name, (result.returncode, result.stderr.strip()), (0, ""))


def prepare(school_id, name, label, start, end):
    call_procedure(f"SQL adds {name} (label {label}) as the next one",
                   f"CALL prepare_academic_year({school_id}, '{name}', '{label}', "
                   f"'{start}', '{end}', NULL);")


def switch(school_id, name):
    call_procedure(f"SQL makes {name} the current one",
                   f"CALL switch_academic_year({school_id}, '{name}');")


def api(school_id, path):
    return f"/api/v1/academics/school/{school_id}{path}"


def get(client, school_id, path):
    status, answer = client.call("GET", api(school_id, path))
    if status != 200:
        sys.exit(f"  FAIL  GET {path} answered {status}: {answer}")
    return answer


def year_ids(client, school_id):
    return {year["yearName"]: year["id"] for year in get(client, school_id, "/years")}


def statuses(client, school_id):
    return {year["yearName"]: (year["yearLabel"], year["status"])
            for year in get(client, school_id, "/years")}


def structure(client, school_id, year_id):
    """The active (class, section) pairs, in the order the API gives them"""
    return [(c["className"], c["sectionName"])
            for c in get(client, school_id, f"/classes?yearId={year_id}")
            if c["status"] == "ACTIVE"]


def add_class(client, who, school_id, year_id, name, order, sections):
    """Adds one row per section. Returns the ID of each."""
    for number, section in enumerate(sections, 1):
        client.ok(f"{who} adds {name} {section or 'without a section'}", "POST",
                  api(school_id, "/classes"),
                  {"academicYearId": year_id, "className": name, "sectionName": section,
                   "room": f"Room {order}{number:02}",
                   "displayOrder": order, "sectionCapacity": 40}, 201)
    return {c["sectionName"]: c["id"] for c in get(client, school_id, f"/classes?yearId={year_id}")
            if c["className"] == name}


def add_subject(client, who, school_id, class_ids, name, code, teacher_id=None):
    client.ok(f"{who} adds the subject {name}", "POST", api(school_id, "/subjects"),
              {"classIds": list(class_ids), "subjectName": name,
               "subjectCode": code, "teacherId": teacher_id}, 201)


def subject_codes(client, school_id, year_id):
    """(class, section, code) of every subject"""
    return sorted((s["className"], s["sectionName"] or "", s["subjectCode"])
                  for s in get(client, school_id, f"/subjects?yearId={year_id}"))


def start():
    if not flow.STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py first (start, then continue).")
    school = json.loads(flow.STATE_FILE.read_text())
    school_id = school["schoolId"]

    print("\n1. Before the module is purchased")
    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    principal = Client().login("Principal", f"principal.{school['tag']}", flow.TEST_PASSWORD)
    principal.ok("Principal cannot open academic management yet", "GET",
                 api(school_id, "/years"), status=403)

    print("\n2. IT admin sets up the college")
    tag = str(int(time.time()))
    today = date.today()
    college_id = root.ok("IT admin registers a college", "POST", "/api/v1/schools", {
        "schoolName": f"E2E Test College {tag}", "addressLine1": "2 Test Road",
        "city": "Pune", "state": "Maharashtra", "country": "India", "pincode": "411001",
        "contactPerson": "Test Director", "contactNumber": "9876543210",
        "email": f"e2e.college.{tag}@example.com", "board": "University",
        "schoolPackage": "STANDARD", "activationStartDate": today.isoformat(),
        "activationEndDate": (today + timedelta(days=365)).isoformat(),
        "status": "ACTIVE"}, 201)["id"]
    director_role = create_role(root, "IT admin", college_id, "Super Admin")

    STATE_FILE.write_text(json.dumps({
        **school, "collegeId": college_id, "collegeTag": tag, "directorRole": director_role}))
    print(f"""
{flow.passed} checks passed. Now run this in MySQL, then run this script with "continue":

INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT s.id, m.id, 'ACTIVE'
FROM schools s
INNER JOIN modules m
    ON m.module_key = 'ACADEMIC_MGMT'
WHERE s.id IN ({school_id}, {college_id});
""")


def give_all_modules(root, name, school_id, role_id):
    purchased = root.ok(f"IT admin reads the modules of the {name}", "GET",
                        f"/api/v1/school-modules/{school_id}")
    check(f"The {name} has Academic Management",
          "ACADEMIC_MGMT" in flow.module_keys(purchased), True)
    root.ok(f"IT admin gives the head of the {name} its modules", "PUT",
            f"/api/v1/school-roles/{role_id}/modules",
            {"schoolModuleMappingIds": [module["id"] for module in purchased]})


def test_school(state, principal):
    school_id = state["schoolId"]
    prepare(school_id, SCHOOL_YEAR, "2026-27", "2026-04-01", "2027-03-31")
    switch(school_id, SCHOOL_YEAR)
    check("The year is current", statuses(principal, school_id),
          {SCHOOL_YEAR: ("2026-27", "CURRENT")})
    year = year_ids(principal, school_id)[SCHOOL_YEAR]

    class_10 = add_class(principal, "Principal", school_id, year, "Class 10", 10, ["A"])
    class_5 = add_class(principal, "Principal", school_id, year, "Class 5", 5, ["A", "B"])
    everyone = [*class_5.values(), *class_10.values()]
    expected = [("Class 5", "A"), ("Class 5", "B"), ("Class 10", "A")]
    check("Class 5 has A and B, and comes before Class 10",
          structure(principal, school_id, year), expected)
    add_subject(principal, "Principal", school_id, everyone, "Mathematics", "MAT-100")
    add_subject(principal, "Principal", school_id, class_5.values(), "English", "ENG-100")
    summary = get(principal, school_id, "/summary")
    check("The counts are 2 classes, 3 sections, 2 subjects",
          [summary[key] for key in ("classCount", "sectionCount", "subjectCount")], [2, 3, 2])

    row = lambda name, section: {"academicYearId": year, "className": name, "sectionName": section,
                                 "displayOrder": 5, "sectionCapacity": 40}
    principal.ok("A second Class 5 A is rejected", "POST", api(school_id, "/classes"),
                 row("class 5", " a "), 409)
    principal.ok("Class 5 without a section, next to A and B, is rejected", "POST",
                 api(school_id, "/classes"), row("Class 5", None), 409)
    nursery = add_class(principal, "Principal", school_id, year, "Nursery", 0, [None])[None]
    principal.ok("A second Nursery without a section is rejected", "POST",
                 api(school_id, "/classes"), row("Nursery", ""), 409)
    principal.ok("Nursery B next to Nursery without a section is rejected", "POST",
                 api(school_id, "/classes"), row("Nursery", "B"), 409)
    one = api(school_id, f"/classes/{nursery}")
    principal.ok("Nursery becomes Nursery A", "PUT", one, {**row("Nursery", "A"), "status": "ACTIVE"})
    nursery_b = add_class(principal, "Principal", school_id, year, "Nursery", 0, ["B"])["B"]
    principal.ok("Nursery A cannot lose its section now", "PUT", one,
                 {**row("Nursery", None), "status": "ACTIVE"}, 409)
    principal.ok("Nursery A cannot be called B", "PUT", one,
                 {**row("Nursery", "B"), "status": "ACTIVE"}, 409)
    for class_id, name in ((nursery, "A"), (nursery_b, "B")):
        principal.ok(f"Nursery {name} becomes inactive", "PUT", api(school_id, f"/classes/{class_id}"),
                     {**row("Nursery", name), "status": "INACTIVE"})

    teacher = Client().login("Teacher", f"teacher.{state['tag']}", flow.TEST_PASSWORD)
    options = teacher.ok("Teacher opens the class dropdown", "GET", api(school_id, "/options"))
    check("Teacher can select Class 5 A",
          [(c["className"], c["sectionName"]) for c in options["classes"]], expected)
    teacher.ok("Teacher cannot add a class", "POST", api(school_id, "/classes"),
               {"academicYearId": year, "className": "Class 6",
                "displayOrder": 6, "sectionCapacity": 40}, 403)

    prepare(school_id, NEXT_SCHOOL_YEAR, "2027-28", "2027-04-01", "2028-03-31")
    next_year = year_ids(principal, school_id)[NEXT_SCHOOL_YEAR]
    check("Next year is waiting, and this year is still current",
          statuses(principal, school_id),
          {SCHOOL_YEAR: ("2026-27", "CURRENT"), NEXT_SCHOOL_YEAR: ("2027-28", "UPCOMING")})
    check("Next year starts with the same classes and sections",
          structure(principal, school_id, next_year), expected)
    check("Next year starts with the same subjects",
          subject_codes(principal, school_id, next_year),
          subject_codes(principal, school_id, year))


def test_college(state, director):
    college_id = state["collegeId"]
    prepare(college_id, ODD, "2026-27", "2026-07-01", "2026-12-31")
    switch(college_id, ODD)
    odd = year_ids(director, college_id)[ODD]
    semester_1 = add_class(director, "Director", college_id, odd, "BSc CS Semester 1", 1, ["A"])
    add_subject(director, "Director", college_id, semester_1.values(), "Programming in C", "CS-101")

    prepare(college_id, EVEN, "2026-27", "2027-01-01", "2027-06-30")
    even = year_ids(director, college_id)[EVEN]
    copied = get(director, college_id, f"/classes?yearId={even}")[0]
    director.ok("Director renames the copied class to Semester 2", "PUT",
                api(college_id, f"/classes/{copied['id']}"),
                {"className": "BSc CS Semester 2", "sectionName": "A", "displayOrder": 1,
                 "sectionCapacity": 40, "status": "ACTIVE"})
    old_subject = get(director, college_id, f"/subjects?yearId={even}")[0]
    director.ok("Director replaces the copied subject", "PUT",
                api(college_id, f"/subjects/{old_subject['id']}"),
                {"subjectName": "Data Structures", "subjectCode": "CS-201",
                 "department": "Computer Science", "status": "ACTIVE"})
    switch(college_id, EVEN)

    check("Both semesters share the year label 2026-27, and Even is current",
          statuses(director, college_id),
          {ODD: ("2026-27", "ARCHIVED"), EVEN: ("2026-27", "CURRENT")})
    check("The Even semester has Semester 2 with section A",
          structure(director, college_id, even), [("BSc CS Semester 2", "A")])
    check("The Odd semester still shows Semester 1",
          structure(director, college_id, odd), [("BSc CS Semester 1", "A")])
    check("Each semester keeps its own subject",
          (subject_codes(director, college_id, odd), subject_codes(director, college_id, even)),
          ([("BSc CS Semester 1", "A", "CS-101")], [("BSc CS Semester 2", "A", "CS-201")]))
    director.ok("The archived Odd semester cannot be changed", "POST",
                api(college_id, "/classes"),
                {"academicYearId": odd, "className": "BSc CS Semester 3",
                 "displayOrder": 3, "sectionCapacity": 40}, 409)
    return odd


def resume():
    if not STATE_FILE.exists():
        sys.exit('Run this script with "start" first.')
    state = json.loads(STATE_FILE.read_text())
    school_id, college_id = state["schoolId"], state["collegeId"]
    director_name = f"director.{state['collegeTag']}"

    print("\n3. The heads get the module")
    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    give_all_modules(root, "school", school_id, state["principalRole"])
    give_all_modules(root, "college", college_id, state["directorRole"])
    root.ok("IT admin creates the director", "POST", "/api/v1/users",
            person(director_name, "Director", state["directorRole"],
                   schoolId=college_id), 201)
    principal = Client().login("Principal", f"principal.{state['tag']}", flow.TEST_PASSWORD)
    director = Client().login("Director", director_name, flow.TEST_PASSWORD)

    print(f"\n4. A school year in school {school_id}")
    test_school(state, principal)
    print(f"\n5. Odd and even semesters in college {college_id}")
    college_year = test_college(state, director)

    print("\n6. School and college stay separate")
    principal.ok("Principal cannot open the college", "GET", api(college_id, "/years"), status=403)
    principal.ok("Principal cannot use a college year in their own school", "GET",
                 api(school_id, f"/classes?yearId={college_year}"), status=404)

    print(f"""
All {flow.passed} checks passed.
Test users: principal.{state['tag']}, teacher.{state['tag']}, {director_name}
(password: TEST_PASSWORD in school_setup_flow.py)
""")


if __name__ == "__main__":
    steps = {"start": start, "continue": resume}
    if len(sys.argv) != 2 or sys.argv[1] not in steps:
        sys.exit(__doc__)
    steps[sys.argv[1]]()
