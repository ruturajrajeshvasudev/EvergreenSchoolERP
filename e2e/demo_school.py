#!/usr/bin/env python3
"""Creates Alfonso School, Kolhapur, as a demo school with data, through the real APIs.

  python3 e2e/demo_school.py

- every module, and six roles with their modules
- the principal, 7 teachers and 3 office staff
- Class 10 A and Class 10 B, each with a class teacher and five subjects with a teacher
- 100 students, 50 in each division, with their guardians

All people are invented. Phone numbers start with 00000 and emails end with example.com,
so none of them can be real. The password of every user is TEST_PASSWORD in
school_setup_flow.py.

The backend must be running, with db/migrations up to 011. Purchased modules and the first
academic year have no API on purpose, so they are added through the mysql command.
Safe to run again: what is there already is kept, and only what is missing is added.

Settings (environment variables): BASE_URL, ROOT_USERNAME, ROOT_PASSWORD, and MYSQL_BIN,
MYSQL_PORT, MYSQL_DATABASE, MYSQL_PASSWORD (default: the one in local.properties).
"""
import os
import subprocess
import sys
from datetime import date, timedelta

import school_setup_flow as flow
from academic_flow import database_password
from school_setup_flow import Client, check

SCHOOL = {
    "schoolName": "Alfonso School", "addressLine1": "1 Demo Road, Tarabai Park",
    "city": "Kolhapur", "state": "Maharashtra", "country": "India", "pincode": "416003",
    "contactPerson": "Vasundhara Ghorpade", "contactNumber": "+91 00000 00001",
    "email": "office@alfonso-school.example.com", "board": "Maharashtra State Board",
    "schoolPackage": "PREMIUM", "activationStartDate": "2026-06-01",
    "activationEndDate": "2027-05-31", "status": "ACTIVE"}

YEAR, YEAR_LABEL, YEAR_START, YEAR_END = "2026-2027", "2026-27", "2026-06-01", "2027-05-31"

# None: every module the school has purchased
ROLES = {
    "Super Admin": None,
    "Academic Coordinator": ["ACADEMIC_MGMT", "STUDENT_MGMT", "ATTENDANCE", "COMMUNICATION"],
    "Teacher": ["STUDENT_MGMT", "ATTENDANCE"],
    "Accountant": ["FEE_MGMT", "EXPENSE_MGMT"],
    "HR Manager": ["HRMS", "USER_MANAGEMENT"],
    "Librarian": ["LIBRARY"]}

PRINCIPAL = "principal.alfonso"

# username: first name, last name, gender, role, department, designation
STAFF = {
    PRINCIPAL: ("Vasundhara", "Ghorpade", "FEMALE", "Super Admin", "Administration", "Principal"),
    "coordinator.alfonso": ("Madhav", "Sardesai", "MALE", "Academic Coordinator", "Science", "Academic Coordinator"),
    "sneha.alfonso": ("Sneha", "Kulkarni", "FEMALE", "Teacher", "Mathematics", "Mathematics Teacher"),
    "anil.alfonso": ("Anil", "Deshmukh", "MALE", "Teacher", "Mathematics", "Mathematics Teacher"),
    "farida.alfonso": ("Farida", "Mulla", "FEMALE", "Teacher", "Science", "Science Teacher"),
    "joseph.alfonso": ("Joseph", "Fernandes", "MALE", "Teacher", "Languages", "English Teacher"),
    "sunita.alfonso": ("Sunita", "Jadhav", "FEMALE", "Teacher", "Languages", "Marathi Teacher"),
    "prakash.alfonso": ("Prakash", "Chougule", "MALE", "Teacher", "Social Science", "Social Science Teacher"),
    "accounts.alfonso": ("Nitin", "Shah", "MALE", "Accountant", "Accounts", "Accountant"),
    "hr.alfonso": ("Rekha", "Nimbalkar", "FEMALE", "HR Manager", "Administration", "HR Manager"),
    "library.alfonso": ("Dilip", "Sutar", "MALE", "Librarian", "Library", "Librarian")}

# section: (room, class teacher)
SECTIONS = {"A": ("Room 201", "sneha.alfonso"), "B": ("Room 202", "anil.alfonso")}

# subject, code, department, the teacher in A, the teacher in B
SUBJECTS = [
    ("Mathematics", "MAT-10", "Mathematics", "sneha.alfonso", "anil.alfonso"),
    ("Science and Technology", "SCI-10", "Science", "farida.alfonso", "coordinator.alfonso"),
    ("English", "ENG-10", "Languages", "joseph.alfonso", "joseph.alfonso"),
    ("Marathi", "MAR-10", "Languages", "sunita.alfonso", "sunita.alfonso"),
    ("Social Science", "SOC-10", "Social Science", "prakash.alfonso", "prakash.alfonso")]

BOYS = ("Aarav Aditya Ajinkya Akash Amey Aniket Atharva Chinmay Darshan Digvijay Ganesh Harshad Imran "
        "Kedar Kunal Mihir Nikhil Omkar Pranav Rohan Sahil Siddharth Tanmay Vedant Yash").split()
GIRLS = ("Aarohi Aditi Ankita Anushka Apurva Bhakti Chaitrali Dhanashree Gauri Isha Janhavi Kavya "
         "Ketaki Mrunal Nikita Pooja Prachi Radhika Rutuja Saniya Sayali Shreya Swarali Tanvi Vaishnavi").split()
SURNAMES = ("Patil Kadam Mane Shinde Powar Bhosale Chavan Salokhe Mohite Kamble Yadav Gaikwad Khot "
            "Desai Joshi Magdum Naik Sawant Thorat Lohar Kumbhar Mali Pathan Jamdar Inamdar").split()
FATHERS = "Sanjay Vijay Rajendra Suresh Mahesh Santosh Ashok Dattatray Balasaheb Shivaji".split()
MOTHERS = "Sangita Vandana Manisha Savita Jayashree Smita Surekha Ujwala Kalpana Archana".split()
JOBS = ["Farmer", "Shop owner", "Engineer", "Teacher", "Bank employee", "Foundry worker", "Doctor", "Driver"]
AREAS = ["Rajarampuri", "Shahupuri", "Tarabai Park", "Nagala Park", "Ruikar Colony", "Kasaba Bawada"]
BLOOD = ["O_POSITIVE", "B_POSITIVE", "A_POSITIVE", "AB_POSITIVE", "O_NEGATIVE", "B_NEGATIVE"]


def sql(statement):
    result = subprocess.run(
        [os.environ.get("MYSQL_BIN", "/usr/local/mysql/bin/mysql"), "--no-defaults", "-N",
         "-h127.0.0.1", "-P" + os.environ.get("MYSQL_PORT", "3306"), "-uroot",
         os.environ.get("MYSQL_DATABASE", "evergreen_school"), "-e", statement],
        env={**os.environ, "MYSQL_PWD": database_password()}, capture_output=True, text=True)
    if result.returncode:
        sys.exit(f"  FAIL  SQL: {result.stderr.strip()}")
    return result.stdout.strip()


def phone(number):
    return f"+91 00000 {number:05d}"


def students(section):
    """The 50 students of a division in the order of their surname: roll number 1 to 50"""
    offset = 0 if section == "A" else 50
    people = []
    for n in range(50):
        girl = n % 2 == 1
        first = (GIRLS if girl else BOYS)[n // 2]
        # Moves the surnames in B, so no name is used twice in the school
        surname = SURNAMES[(n * 7 + (0 if section == "A" else 11)) % 25]
        people.append((surname, first, "FEMALE" if girl else "MALE"))
    for roll, (surname, first, gender) in enumerate(sorted(people), 1):
        n = offset + roll
        father, mother = FATHERS[n * 3 % 10], MOTHERS[n * 7 % 10]
        joined = 2021 + n % 6
        guardians = [
            {"guardianName": f"{father} {surname}", "relationship": "FATHER", "mobile": phone(1000 + n),
             "email": f"parent{n:03d}@example.com", "occupation": JOBS[n % 8], "isPrimaryContact": True},
            {"guardianName": f"{mother} {surname}", "relationship": "MOTHER", "mobile": phone(2000 + n),
             "isPrimaryContact": False}]
        yield {
            "admissionNumber": f"ALF-{n:03d}", "admissionDate": f"{joined}-06-15",
            "firstName": first, "middleName": father, "lastName": surname, "gender": gender,
            "dateOfBirth": (date(2010, 7, 1) + timedelta(days=n * 37 % 330)).isoformat(),
            "bloodGroup": BLOOD[n % 6],
            "address": f"{n} Demo Lane, {AREAS[n % 6]}, Kolhapur 416003",
            "guardians": guardians, "rollNumber": str(roll)}


def main():
    print("\n1. School, modules and academic year")
    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    schools, page = [], {"last": False}
    while not page["last"]:
        page = root.call("GET", f"/api/v1/schools?size=100&page={page.get('number', -1) + 1}")[1]
        schools += page["content"]
    check("The backend and the mysql command use the same database",
          sorted(s["id"] for s in schools),
          sorted(int(i) for i in sql("SELECT id FROM schools WHERE deleted_at IS NULL").split()))
    school = next((s for s in schools if s["email"] == SCHOOL["email"]), None)
    if school is None:
        school = root.ok("Alfonso School is registered", "POST", "/api/v1/schools", SCHOOL, 201)
    school_id = school["id"]
    sql(f"""INSERT INTO school_module_mapping (school_id, module_id, status)
            SELECT {school_id}, m.id, 'ACTIVE' FROM modules m
            WHERE m.status = 'ACTIVE' AND NOT EXISTS (
                SELECT 1 FROM school_module_mapping x
                WHERE x.school_id = {school_id} AND x.module_id = m.id)""")
    all_modules = sql("SELECT module_key FROM modules WHERE status = 'ACTIVE'").split()
    mapping = {m["moduleKey"]: m["id"]
               for m in root.call("GET", f"/api/v1/school-modules/{school_id}")[1]}
    check(f"The school has all {len(all_modules)} modules", sorted(mapping), sorted(all_modules))
    if not sql(f"SELECT 1 FROM academic_years WHERE school_id = {school_id}"):
        sql(f"""CALL prepare_academic_year({school_id}, '{YEAR}', '{YEAR_LABEL}',
                                           '{YEAR_START}', '{YEAR_END}', NULL);
                CALL switch_academic_year({school_id}, '{YEAR}')""")

    print("\n2. Roles, principal and staff")
    roles_path = f"/api/v1/school-roles/school/{school_id}"

    def add_role(client, name):
        find = lambda: {r["roleName"]: r["id"] for r in client.call("GET", roles_path)[1]}
        if name not in find():
            client.ok(f"Role {name}", "POST", roles_path, {"roleName": name}, 201)
        role = find()[name]
        client.ok(f"Modules of {name}", "PUT", f"/api/v1/school-roles/{role}/modules",
                  {"schoolModuleMappingIds": [mapping[k] for k in ROLES[name] or mapping]})
        return role

    def users():
        return {u["username"]: u["id"] for u in
                root.call("GET", f"/api/v1/users/school/{school_id}?size=100")[1]["content"]}

    def add_user(client, username, role):
        if username in users():
            return
        first, last, gender, _, department, designation = STAFF[username]
        number = list(STAFF).index(username) + 1
        teaching = STAFF[username][3] in ("Teacher", "Academic Coordinator")
        client.ok(f"{designation}: {first} {last}", "POST", "/api/v1/users", {
            "schoolId": school_id, "firstName": first, "lastName": last, "username": username,
            "password": flow.TEST_PASSWORD, "gender": gender, "mobile": phone(100 + number),
            "email": f"{username}@example.com", "employeeCode": f"ALF-T{number:02d}",
            "dateOfBirth": f"{1974 + number}-03-15", "address": f"{number} Demo Colony, Kolhapur 416003",
            "department": department, "designation": designation,
            "staffType": "TEACHING" if teaching else "NON_TEACHING", "employmentType": "FULL_TIME",
            "joiningDate": f"{2014 + number}-06-10", "emergencyContactName": f"Family of {first}",
            "emergencyContactNumber": phone(300 + number), "roleIds": [role]}, 201)

    # The IT admin makes the head of the school, who makes everything else
    add_user(root, PRINCIPAL, add_role(root, "Super Admin"))
    principal = Client().login("Principal", PRINCIPAL, flow.TEST_PASSWORD)
    roles = {name: add_role(principal, name) for name in ROLES if name != "Super Admin"}
    for username in STAFF:
        if username != PRINCIPAL:
            add_user(principal, username, roles[STAFF[username][3]])
    staff = users()

    print("\n3. Class 10 A and B, with class teachers and subjects")
    academics = f"/api/v1/academics/school/{school_id}"
    year_id = next(y["id"] for y in principal.call("GET", f"{academics}/years")[1]
                   if y["status"] == "CURRENT")
    get_classes = lambda: {c["sectionName"]: c for c in principal.call("GET", f"{academics}/classes")[1]
                           if c["className"] == "Class 10"}
    for section, (room, class_teacher) in SECTIONS.items():
        if section not in get_classes():
            principal.ok(f"Class 10 {section}", "POST", f"{academics}/classes", {
                "academicYearId": year_id, "className": "Class 10", "sectionName": section,
                "room": room, "displayOrder": 10, "sectionCapacity": 50,
                "classTeacherId": staff[class_teacher]}, 201)
    classes = get_classes()
    get_subjects = lambda: {(s["sectionName"], s["subjectCode"]): (s["teacher"] or {}).get("id")
                            for s in principal.call("GET", f"{academics}/subjects")[1]}
    existing = get_subjects()
    for name, code, department, *teachers in SUBJECTS:
        for section, teacher in zip(SECTIONS, teachers):
            if (section, code) not in existing:
                principal.ok(f"{name} in 10 {section}", "POST", f"{academics}/subjects", {
                    "classIds": [classes[section]["id"]], "subjectName": name, "subjectCode": code,
                    "department": department, "teacherId": staff[teacher]}, 201)

    print("\n4. Students (one user may send 100 requests a minute, so this can wait once)")
    students_path = f"/api/v1/students/school/{school_id}"

    def registered(section):
        return principal.call("GET", f"{students_path}?size=100&classId={classes[section]['id']}")[1]["content"]

    for section in SECTIONS:
        done = {s["admissionNumber"] for s in registered(section)}
        for student in students(section):
            if student["admissionNumber"] in done:
                continue
            roll = student.pop("rollNumber")
            status, answer = principal.call("POST", students_path, {**student, "academicMapping": {
                "academicYearId": year_id, "classId": classes[section]["id"], "rollNumber": roll}})
            if status != 201:
                sys.exit(f"  FAIL  Student {student['admissionNumber']}: {status} {answer}")

    print("\n5. Check what was saved")
    for section in SECTIONS:
        rows = registered(section)
        check(f"Class 10 {section} has 50 students with roll numbers 1 to 50",
              sorted(int(s["rollNumber"]) for s in rows), list(range(1, 51)))
    everyone = registered("A") + registered("B")
    check("100 students, and no name twice",
          len({(s["firstName"], s["lastName"]) for s in everyone}), 100)
    check("Five subjects in each division, each with the right teacher", get_subjects(),
          {(section, code): staff[teacher] for _, code, _, *teachers in SUBJECTS
           for section, teacher in zip(SECTIONS, teachers)})
    for username, (first, _, _, role, _, _) in STAFF.items():
        user = Client().login(first, username, flow.TEST_PASSWORD)
        profile = user.call("GET", "/api/v1/users/me")[1]
        check(f"{first} has the role {role} and its modules",
              (profile["schoolId"], [r["roleName"] for r in profile["roles"]],
               sorted(m["moduleKey"] for m in profile["modules"])),
              (school_id, [role], sorted(ROLES[role] or all_modules)))
    check("Each division has its class teacher",
          {section: (c.get("classTeacher") or {}).get("id") for section, c in get_classes().items()},
          {section: staff[teacher] for section, (_, teacher) in SECTIONS.items()})

    print(f"\nAlfonso School is ready. School ID: {school_id}")
    print(f"Logins (password: TEST_PASSWORD in e2e/school_setup_flow.py): {', '.join(STAFF)}")


if __name__ == "__main__":
    main()
