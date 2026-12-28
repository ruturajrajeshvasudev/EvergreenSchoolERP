#!/usr/bin/env python3
"""Checks every API of the backend: positive, negative, boundary, security and parallel calls.

  python3 e2e/audit_flow.py [report.json]

It makes two new test schools with every module, and uses each one's data to attack the
other. Run it ONLY against a separate test database, never against the real one: it adds
schools, users, students and payments. The backend must be running with a high limit per
user, for example --app.rate-limit.user.limit=100000 --app.rate-limit.login-ip.limit=100000
--app.rate-limit.anonymous-ip.limit=100000, and with db/migrations up to the newest one.

Settings (environment variables): those of demo_school.py. MYSQL_DATABASE is required, so
that nobody starts it against the real database by mistake. GENERAL_LOG is the path of
MySQL's general log file: if it is set, the database calls of each API are counted.
"""
import base64
import json
import os
import re
import sys
import time
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

import school_setup_flow as flow
from demo_school import sql
from school_setup_flow import Client, person

P = flow.TEST_PASSWORD
TAG = str(time.time_ns() // 1_000_000)
TODAY = date.today()
LOG = os.environ.get("GENERAL_LOG")
results, counts = [], {}


# --------------------------------------------------------------- helpers
def record(api, kind, scenario, expected, actual, answer=None):
    several = isinstance(expected, tuple) and not isinstance(actual, tuple)
    ok = actual in expected if several else actual == expected
    results.append({"api": api, "kind": kind, "scenario": scenario,
                    "expected": str(expected), "actual": str(actual), "passed": ok})
    if not ok:
        print(f"  FAIL  [{kind}] {api}: {scenario}: expected {expected}, got {actual} {str(answer)[:300]}")
    return ok


def template(path):
    path = path.split("?")[0]
    return re.sub(r"/\d+(?=/|$)", "/{id}", path)


def go(client, kind, scenario, expected, method, path, body=None):
    """One call. Every answer must also be free of technical details."""
    api = f"{method} {template(path)}"
    status, answer = client.call(method, path, body)
    record(api, kind, scenario, expected, status, answer)
    text = json.dumps(answer, default=str)
    if re.search(r"passwordHash|password_hash|\$2[aby]\$|SQLException|org\.(spring|hibernate)|"
                 r"com\.(mysql|example)|refresh_token_hash", text):
        record(api, "security", scenario + ": nothing technical or secret in the answer", True, False, answer)
    if status >= 400 and not (isinstance(answer, dict) and answer.get("message")):
        record(api, "negative", scenario + ": the error has a message", True, False, answer)
    return answer


def parallel(calls):
    with ThreadPoolExecutor(len(calls)) as pool:
        return list(pool.map(lambda call: call(), calls))


def count(client, method, path, body=None):
    """The database calls of one API call: (data statements, everything sent to MySQL)"""
    if not LOG:
        return
    api = f"{method} {template(path)}"
    time.sleep(0.03)
    start = os.path.getsize(LOG)
    status, _ = client.call(method, path, body)
    time.sleep(0.03)
    with open(LOG, errors="replace") as log:
        log.seek(start)
        sent = re.findall(r"^\S+Z\s+\d+ (?:Query|Execute|Prepare)\t(.*(?:\n(?!\S+Z\s+\d+ ).*)*)", log.read(), re.M)
    data = [s for s in sent if re.match(r"\s*(/\*.*?\*/\s*)*(SELECT|INSERT|UPDATE|DELETE|WITH)\b(?!\s+@@)", s, re.I | re.S)]
    if api not in counts and status < 400:
        counts[api] = {"data": len(data), "all": len(sent)}


def login(username, password=P):
    client = Client()
    _, csrf = client.call("GET", "/api/auth/csrf")
    status, answer = client.call("POST", "/api/auth/login", {"username": username, "password": password},
                                 {csrf["headerName"]: csrf["token"]})
    client.csrf = {csrf["headerName"]: csrf["token"]}
    client.token = answer.get("accessToken") if status == 200 else None
    client.answer, client.status = answer, status
    return client


# --------------------------------------------------------------- one complete school
class School:
    def __init__(self, root, name):
        self.name, tag = name, f"{name}{TAG}"
        body = {"schoolName": f"Audit {name} {TAG}", "addressLine1": "1 Test Road", "city": "Pune",
                "state": "Maharashtra", "country": "India", "pincode": "411001",
                "contactPerson": "Test", "contactNumber": "9876543210",
                "email": f"{tag}@example.com", "board": "CBSE", "schoolPackage": "BASIC",
                "activationStartDate": str(TODAY - timedelta(days=400)),
                "activationEndDate": str(TODAY + timedelta(days=400)), "status": "ACTIVE"}
        self.body = body
        self.id = go(root, "positive", "IT admin creates a school", 201, "POST", "/api/v1/schools", body)["id"]
        s = self.id
        roles = f"/api/v1/school-roles/school/{s}"
        go(root, "negative", "the first role must be Super Admin", 409, "POST", roles, {"roleName": "Teacher"})
        go(root, "positive", "Super Admin role", 201, "POST", roles, {"roleName": "Super Admin"})
        sql(f"INSERT INTO school_module_mapping (school_id, module_id, status) SELECT {s}, id, 'ACTIVE' FROM modules")
        for role in ("Teacher", "Office", "Empty"):
            go(root, "positive", "another role", 201, "POST", roles, {"roleName": role})
        self.roles = {r["roleName"]: r["id"] for r in go(root, "positive", "all roles", 200, "GET", roles)}
        modules = go(root, "positive", "purchased modules", 200, "GET", f"/api/v1/school-modules/{s}")
        self.modules = {m["moduleKey"]: m["id"] for m in modules}
        go(root, "positive", "Super Admin gets every module", 200, "PUT",
           f"/api/v1/school-roles/{self.roles['Super Admin']}/modules",
           {"schoolModuleMappingIds": list(self.modules.values())})
        go(root, "positive", "Teacher gets the student module", 200, "PUT",
           f"/api/v1/school-roles/{self.roles['Teacher']}/modules",
           {"schoolModuleMappingIds": [self.modules["STUDENT_MGMT"]]})
        go(root, "positive", "Office gets users and HRMS", 200, "PUT",
           f"/api/v1/school-roles/{self.roles['Office']}/modules",
           {"schoolModuleMappingIds": [self.modules["USER_MANAGEMENT"], self.modules["HRMS"]]})
        self.names = {who: f"{who}.{tag}" for who in ("head", "teacher", "office", "nobody", "victim")}
        self.ids = {"head": go(root, "positive", "IT admin creates the head", 201, "POST", "/api/v1/users",
                               person(self.names["head"], "Head", self.roles["Super Admin"], schoolId=s))["id"]}
        self.head = login(self.names["head"])
        for who, role in (("teacher", "Teacher"), ("office", "Office"), ("nobody", None), ("victim", "Teacher")):
            body = person(self.names[who], who.title(), self.roles.get(role))
            if role is None:
                body["roleIds"] = []
            self.ids[who] = go(self.head, "positive", "the head creates staff", 201, "POST", "/api/v1/users", body)["id"]
        self.teacher, self.office, self.nobody = (login(self.names[w]) for w in ("teacher", "office", "nobody"))
        sql(f"CALL prepare_academic_year({s}, '2025-2026', '2025-26', '{TODAY.year - 1}-04-01', '{TODAY.year}-03-31', NULL)")
        sql(f"CALL switch_academic_year({s}, '2025-2026')")
        sql(f"CALL prepare_academic_year({s}, '2026-2027', '2026-27', '{TODAY.year}-04-01', '{TODAY.year + 1}-03-31', NULL)")
        sql(f"CALL switch_academic_year({s}, '2026-2027')")
        a = self.academics = f"/api/v1/academics/school/{s}"
        years = {y["status"]: y["id"] for y in go(self.head, "positive", "years", 200, "GET", a + "/years")}
        self.year, self.old_year = years["CURRENT"], years["ARCHIVED"]
        for section in ("A", "B"):
            go(self.head, "positive", "a class", 201, "POST", a + "/classes", self.class_body(section))
        self.classes = {c["sectionName"]: c["id"] for c in go(self.head, "positive", "classes", 200, "GET", a + "/classes")}
        go(self.head, "positive", "a subject for two classes", 201, "POST", a + "/subjects",
           {"classIds": list(self.classes.values()), "subjectName": "Maths", "subjectCode": "MAT",
            "teacherId": self.ids["teacher"]})
        self.subject = go(self.head, "positive", "subjects", 200, "GET", a + "/subjects")[0]["id"]
        self.students_path = f"/api/v1/students/school/{s}"
        self.students = [go(self.head, "positive", "a student", 201, "POST", self.students_path,
                            self.student(n))["id"] for n in range(1, 7)]
        f = self.fees = f"/api/v1/fees/school/{s}"
        for fee, often in (("Tuition", "YEARLY"), ("Exam", "SEMESTER")):
            go(self.head, "positive", "a fee type", 201, "POST", f + "/types", {"feeName": fee, "chargeFrequency": often})
        self.types = {t["feeName"]: t["id"] for t in go(self.head, "positive", "fee types", 200, "GET", f + "/types")}
        go(self.head, "positive", "a fee structure", 201, "POST", f + "/structures", self.structure("Regular"))
        self.structure_id = go(self.head, "positive", "structures", 200, "GET", f + "/structures")[0]["structures"][0]
        self.structure_id = self.structure_id.get("id") or self.structure_id.get("structureId")
        go(self.head, "positive", "assign fees", 200, "POST", f + "/assignments", self.assign(self.students[:3]))
        h = self.hrms = f"/api/v1/hrms/school/{s}"
        go(self.head, "positive", "leave type", 201, "POST", h + "/leave-types", self.leave_type("Casual leave", 10))
        go(self.head, "positive", "leave type with HR approval", 201, "POST", h + "/leave-types",
           self.leave_type("Maternity", 180, needsHrApproval=True, longLeave=True))
        self.leave_types = {t["typeName"]: t["id"] for t in go(self.head, "positive", "leave types", 200, "GET", h + "/leave-types")}
        self.leave_start = self.next_monday(8)
        self.leave = go(self.teacher, "positive", "apply for leave", 201, "POST", "/api/v1/hrms/me/leaves",
                        self.leave_body(self.leave_start))["id"]
        day = self.next_monday(40)
        go(self.head, "positive", "a holiday", 201, "POST", h + "/holidays", {"holidayName": "Founders day", "startDate": str(day)})
        self.holiday = go(self.head, "positive", "holidays", 200, "GET",
                          f"{h}/holidays?from={day}&to={day}")[0]["id"]
        self.calendar = f"/api/v1/calendar/school/{s}"
        self.event = go(self.head, "positive", "an event", 201, "POST", self.calendar + "/events",
                        {"heading": "Annual gathering", "startDate": str(self.next_monday(200))})["id"]
        t = self.timetable = f"/api/v1/timetable/school/{s}"
        go(self.head, "positive", "school timings", 201, "POST", t + "/timings", self.timings())
        self.periods = {p["name"]: p["id"] for p in go(self.head, "positive", "school timings", 200, "GET", t + "/timings")["periods"]}
        week = f"{t}/classes/{self.classes['A']}"
        go(self.teacher, "positive", "the class teacher adds a lesson", 201, "POST", week + "/slots", {"slots": [self.lesson()]})
        self.slot = go(self.teacher, "positive", "the week of the class", 200, "GET", week)["slots"][0]["id"]
        x = self.exams = f"/api/v1/exams/school/{s}"
        go(self.head, "positive", "grades", 200, "PUT", x + "/grades", self.grades())
        self.exam = go(self.head, "positive", "an exam", 201, "POST", x, self.exam_body())["id"]
        self.exam_class = f"/{self.exam}/classes/{self.classes['A']}"
        go(self.head, "positive", "open the exam", 200, "POST", f"{x}/{self.exam}/open")
        go(self.teacher, "positive", "the class teacher sets the maximum marks", 200, "PUT", x + self.exam_class + "/subjects", self.out_of())
        go(self.teacher, "positive", "and enters marks", 200, "PUT", f"{x}{self.exam_class}/subjects/{self.subject}/marks", self.marks())

    @staticmethod
    def grades():
        return {"grades": [{"grade": "A", "minPercentage": 60}, {"grade": "B", "minPercentage": 0}]}

    def exam_body(self, **changes):
        return {"examName": "Yearly exam", "startDate": f"{TODAY.year}-12-01", "endDate": f"{TODAY.year}-12-10", "classIds": [self.classes["A"]], **changes}

    def out_of(self):
        return {"subjects": [{"subjectId": self.subject, "theoryMaxMarks": 50, "theoryPassingMarks": 18}]}

    def marks(self):
        return {"marks": [{"studentId": self.students[0], "theory": 40}]}

    @staticmethod
    def timings(periods=None, **changes):
        """8 to 2 with six periods, two short breaks and lunch"""
        day = periods or [("PERIOD", "Period 1", "08:00", "08:45"), ("PERIOD", "Period 2", "08:45", "09:30"),
                          ("BREAK", "Short break 1", "09:30", "09:45"), ("PERIOD", "Period 3", "09:45", "10:30"),
                          ("PERIOD", "Period 4", "10:30", "11:15"), ("BREAK", "Lunch break", "11:15", "12:00"),
                          ("PERIOD", "Period 5", "12:00", "12:45"), ("BREAK", "Short break 2", "12:45", "13:00"),
                          ("PERIOD", "Period 6", "13:00", "14:00")]
        return {"startTime": "08:00", "endTime": "14:00", "periods": [
            {"type": p[0], "name": p[1], "startTime": p[2], "endTime": p[3], **({"id": p[4]} if len(p) > 4 else {})} for p in day], **changes}

    def lesson(self, day="MONDAY", period="Period 1", **changes):
        return {"subjectId": self.subject, "day": day, "periodId": self.periods[period], **changes}

    @staticmethod
    def next_monday(days):
        day = TODAY + timedelta(days=days)
        return day + timedelta(days=-day.weekday() % 7)

    def class_body(self, section, **changes):
        return {"academicYearId": getattr(self, "year", None), "className": "Class 5", "sectionName": section,
                "displayOrder": 5, "sectionCapacity": 40, "classTeacherId": self.ids["teacher"], **changes}

    def student(self, n, section="A", **changes):
        return {"admissionNumber": f"ADM-{n}", "admissionDate": "2026-04-01", "firstName": "Asha",
                "lastName": f"Patil{n}", "gender": "FEMALE", "dateOfBirth": "2015-06-12",
                "guardians": [{"guardianName": "Suresh Patil", "relationship": "FATHER", "mobile": "9876500001",
                               "isPrimaryContact": True}],
                "academicMapping": {"academicYearId": self.year, "classId": self.classes[section],
                                    "rollNumber": str(n)}, **changes}

    def structure(self, name, **changes):
        return {"classIds": [self.classes["A"]], "structureName": name, "fees": [
            {"feeTypeId": self.types["Tuition"], "amount": 1000, "dueDate": "2026-06-30"},
            {"feeTypeId": self.types["Exam"], "amount": 200.50, "dueDate": "2026-06-30"}], **changes}

    def assign(self, students, **changes):
        return {"studentIds": students, "academicYearId": self.year, "feeStructureId": self.structure_id, **changes}

    def payment(self, student, fee, amount, **changes):
        return {"studentId": student, "paymentDate": str(TODAY), "paymentMode": "CASH",
                "items": [{"studentFeeId": fee, "amount": amount}], **changes}

    def account(self, student):
        return self.head.call("GET", f"{self.fees}/students/{student}")[1]

    @staticmethod
    def leave_type(name, days, **changes):
        return {"typeName": name, "daysPerYear": days, "needsHrApproval": False, "longLeave": False, "paid": True, **changes}

    def leave_body(self, start, end=None, **changes):
        return {"leaveTypeId": self.leave_types["Casual leave"], "startDate": str(start),
                "endDate": str(end or start), "reason": "Private work", **changes}


def update_body(first="New", **changes):
    body = person("x", first, 1)
    for key in ("username", "password", "roleIds"):
        del body[key]
    return {**body, **changes}


# --------------------------------------------------------------- every protected API
def protected_apis(s, t):
    """(method, path, body, authorities that open it) with the IDs of school s. t: whose IDs"""
    u, r = "/api/v1/users", "/api/v1/school-roles"
    a, st, f, h = (p.replace(f"/{t.id}", f"/{s}") for p in (t.academics, t.students_path, t.fees, t.hrms))
    tt = t.timetable.replace(f"/{t.id}", f"/{s}")
    ex = t.exams.replace(f"/{t.id}", f"/{s}")
    pr = f"/api/v1/promotions/school/{s}"
    xm = f"{ex}{t.exam_class}/subjects/{t.subject}/marks"
    ug, rm, ac, sm, fm, hr = "USER", "ROLE", "ACADEMIC", "STUDENT", "FEE", "HRMS"
    return [
        ("POST", u, person("race." + TAG, "X", t.roles["Empty"], schoolId=s), {ug}),
        ("GET", f"{u}/{t.ids['victim']}", None, {ug, hr}),
        ("GET", f"{u}/school/{s}", None, {ug, hr}),
        ("PUT", f"{u}/{t.ids['victim']}", update_body(), {ug}),
        ("PATCH", f"{u}/{t.ids['victim']}/block", None, {ug}),
        ("PATCH", f"{u}/{t.ids['victim']}/unblock", None, {ug}),
        ("DELETE", f"{u}/{t.ids['victim']}", None, {ug}),
        ("GET", f"/api/v1/school-modules/{s}", None, {rm}),
        ("POST", f"{r}/school/{s}", {"roleName": "Intruder"}, {rm}),
        ("GET", f"{r}/school/{s}", None, {rm}),
        ("GET", f"{r}/school/{s}/{t.roles['Empty']}", None, {rm}),
        ("PUT", f"{r}/school/{s}/{t.roles['Empty']}", {"roleName": "Hacked", "status": "ACTIVE"}, {rm}),
        ("GET", f"{r}/{t.roles['Empty']}/modules", None, {rm}),
        ("PUT", f"{r}/{t.roles['Empty']}/modules", {"schoolModuleMappingIds": []}, {rm}),
        ("GET", f"{a}/years", None, {ac}),
        ("GET", f"{a}/summary", None, {ac}),
        ("GET", f"{a}/options", None, {ac, sm, fm}),
        ("GET", f"{a}/classes", None, {ac}),
        ("POST", f"{a}/classes", t.class_body("Z"), {ac}),
        ("PUT", f"{a}/classes/{t.classes['A']}", {**t.class_body("A"), "status": "ACTIVE"}, {ac}),
        ("GET", f"{a}/subjects", None, {ac}),
        ("GET", f"{a}/subjects/teachers", None, {ac}),
        ("POST", f"{a}/subjects", {"classIds": [t.classes["A"]], "subjectName": "X", "subjectCode": "X1"}, {ac}),
        ("PUT", f"{a}/subjects/{t.subject}", {"subjectName": "Maths", "subjectCode": "MAT", "status": "ACTIVE"}, {ac}),
        ("GET", f"{a}/subjects/teachers/{t.ids['teacher']}", None, {ac}),
        ("PATCH", f"{a}/subjects/{t.subject}/teacher", {"teacherId": t.ids['teacher']}, {ac}),
        ("PATCH", f"{a}/classes/{t.classes['A']}/class-teacher", {"teacherId": t.ids['teacher']}, {ac}),
        ("POST", st, t.student(900), {sm}),
        ("GET", st, None, {sm}),
        ("GET", f"{st}/{t.students[0]}", None, {sm}),
        ("PUT", f"{st}/{t.students[0]}", t.student(1), {sm}),
        ("PATCH", f"{st}/{t.students[0]}/status", {"status": "ACTIVE"}, {sm}),
        ("GET", f"{f}/types", None, {fm}),
        ("POST", f"{f}/types", {"feeName": "Bus", "chargeFrequency": "YEARLY"}, {fm}),
        ("PUT", f"{f}/types/{t.types['Exam']}", {"feeName": "Exam", "chargeFrequency": "SEMESTER", "status": "ACTIVE"}, {fm}),
        ("GET", f"{f}/structures", None, {fm}),
        ("POST", f"{f}/structures", t.structure("Second"), {fm}),
        ("PUT", f"{f}/structures/{t.structure_id}", {**t.structure("Regular"), "status": "ACTIVE"}, {fm}),
        ("GET", f"{f}/structures/{t.structure_id}/students", None, {fm}),
        ("POST", f"{f}/assignments", t.assign(t.students[:3]), {fm}),
        ("GET", f"{f}/students", None, {fm}),
        ("GET", f"{f}/students/{t.students[0]}", None, {fm}),
        ("PUT", f"{f}/student-fees/{t.fee_id}", {"amount": 1000, "dueDate": "2026-07-31", "status": "ACTIVE"}, {fm}),
        ("POST", f"{f}/payments", t.payment(t.students[0], t.fee_id, 1), {fm}),
        ("GET", f"{f}/payments", None, {fm}),
        ("GET", f"{h}/settings", None, {hr}),
        ("PUT", f"{h}/settings", {"weeklyOffs": ["SUNDAY"], "leaveYearStartMonth": 4}, {hr}),
        ("GET", f"{h}/leave-types", None, {hr, "STAFF"}),
        ("POST", f"{h}/leave-types", t.leave_type("Sick leave", 5), {hr}),
        ("PUT", f"{h}/leave-types/{t.leave_types['Casual leave']}",
         {**t.leave_type("Casual leave", 10), "status": "ACTIVE"}, {hr}),
        ("GET", f"{h}/holidays", None, {hr, "STAFF"}),
        ("POST", f"{h}/holidays", {"holidayName": "X", "startDate": str(t.next_monday(60))}, {hr}),
        ("DELETE", f"{h}/holidays/{t.holiday}", None, {hr}),
        ("GET", f"{h}/leaves", None, {hr}),
        ("POST", f"{h}/leaves", t.leave_body(t.next_monday(70), userId=t.ids["nobody"]), {hr}),
        ("GET", f"{h}/leave-balances", None, {hr}),
        ("GET", f"{h}/attendance", None, {hr}),
        ("GET", f"/api/v1/calendar/school/{s}", None, {"EVERYBODY"}),
        ("GET", f"/api/v1/calendar/school/{s}/upcoming", None, {"EVERYBODY"}),
        ("POST", f"/api/v1/calendar/school/{s}/events", {"heading": "X", "startDate": str(TODAY)}, {"HEAD"}),
        ("PUT", f"/api/v1/calendar/school/{s}/events/{t.event}", {"heading": "Y", "startDate": str(TODAY)}, {"HEAD"}),
        ("DELETE", f"/api/v1/calendar/school/{s}/events/{t.event}", None, {"HEAD"}),
        ("PUT", f"{h}/attendance", {"date": str(t.work_day), "entries": [
            {"userId": t.ids["nobody"], "status": "PRESENT"}]}, {hr}),
        ("GET", f"{h}/attendance/report", None, {hr}),
        ("GET", f"{tt}/timings", None, {"EVERYBODY"}),
        ("POST", f"{tt}/timings", t.timings(), {"SUPER"}),
        ("PUT", f"{tt}/timings", t.timings(), {"SUPER"}),
        ("GET", f"{tt}/classes/{t.classes['A']}", None, {"EVERYBODY"}),
        ("GET", f"{tt}/teachers/{t.ids['teacher']}", None, {"EVERYBODY"}),
        ("POST", f"{tt}/classes/{t.classes['A']}/slots", {"slots": [t.lesson("FRIDAY")]}, {"SUPER", "CLASS_TEACHER"}),
        ("PUT", f"{tt}/classes/{t.classes['A']}/slots/{t.slot}", t.lesson("FRIDAY"), {"SUPER", "CLASS_TEACHER"}),
        ("DELETE", f"{tt}/classes/{t.classes['A']}/slots/{t.slot}", None, {"SUPER", "CLASS_TEACHER"}),
        ("GET", ex, None, {"EVERYBODY"}),
        ("POST", ex, t.exam_body(examName="Intruder"), {"SUPER"}),
        ("GET", f"{ex}/{t.exam}", None, {"SUPER"}),
        ("PUT", f"{ex}/{t.exam}", t.exam_body(examName="Hacked"), {"SUPER"}),
        ("DELETE", f"{ex}/{t.exam}", None, {"SUPER"}),
        ("POST", f"{ex}/{t.exam}/open", None, {"SUPER"}),
        ("POST", f"{ex}{t.exam_class}/reopen", None, {"SUPER"}),
        ("GET", f"{ex}/grades", None, {"EVERYBODY"}),
        ("PUT", f"{ex}/grades", {"grades": [{"grade": "Z", "minPercentage": 0}]}, {"SUPER"}),
        ("GET", f"{ex}{t.exam_class}", None, {"SUPER", "CLASS_TEACHER"}),
        ("PUT", f"{ex}{t.exam_class}/subjects", t.out_of(), {"SUPER", "CLASS_TEACHER"}),
        ("GET", xm, None, {"SUPER", "CLASS_TEACHER"}),
        ("PUT", xm, t.marks(), {"SUPER", "CLASS_TEACHER"}),
        ("POST", f"{ex}{t.exam_class}/lock", None, {"SUPER", "CLASS_TEACHER"}),
        ("GET", f"{ex}{t.exam_class}/results", None, {"SUPER", "CLASS_TEACHER"}),
        ("GET", f"{ex}/{t.exam}/students/{t.students[0]}/report-card", None, {"SUPER", "CLASS_TEACHER"}),
        ("GET", f"{pr}/requests", None, {"SUPER"}),
        ("GET", f"{pr}/classes/{t.classes['A']}", None, {"SUPER", "CLASS_TEACHER"}),
        ("PUT", f"{pr}/classes/{t.classes['A']}/request", {"lastClass": True}, {"SUPER", "CLASS_TEACHER"}),
        ("POST", f"{pr}/classes/{t.classes['A']}/approve", {"lastClass": True}, {"SUPER"}),
        ("POST", f"{pr}/classes/{t.classes['A']}/return", {"reason": "X"}, {"SUPER"}),
    ]


SELF_APIS = [("GET", "/api/v1/users/me", None), ("PUT", "/api/v1/users/me/password",
             {"currentPassword": "x", "newPassword": "Another@123456"}),
             ("GET", "/api/auth/me", None), ("POST", "/api/auth/logout-all", None),
             ("GET", "/api/v1/hrms/me/leave-balance", None), ("GET", "/api/v1/hrms/me/leaves", None),
             ("POST", "/api/v1/hrms/me/leaves", {}), ("GET", "/api/v1/hrms/approvals", None),
             ("PATCH", "/api/v1/hrms/leaves/1/decision", {"decision": "APPROVED"}),
             ("PATCH", "/api/v1/hrms/leaves/1/cancel", None), ("GET", "/api/v1/hrms/me/attendance", None),
             ("GET", "/api/v1/academics/school/1/subjects/mine", None), ("GET", "/api/v1/modules", None),
             ("GET", "/api/v1/schools", None), ("GET", "/api/v1/schools/1", None),
             ("POST", "/api/v1/schools", {}), ("PUT", "/api/v1/schools/1", {}), ("DELETE", "/api/v1/schools/1", None)]


def access(root, a, b):
    print("\nAccess: without a login, without the module, and across schools")
    outsider = Client()
    for method, path, body in [(m, p, x) for m, p, x, _ in protected_apis(a.id, a)] + SELF_APIS:
        go(outsider, "security", "without a login", 401, method, path, body)
    # The teacher has STUDENT, the office has USER and HRMS, nobody has no role at all
    for who, client, has in (("staff without a role", a.nobody, {"STAFF", "EVERYBODY"}), ("teacher", a.teacher, {"STUDENT", "STAFF", "EVERYBODY", "CLASS_TEACHER"}),
                             ("office", a.office, {"USER", "HRMS", "STAFF", "EVERYBODY"})):
        for method, path, body, needs in protected_apis(a.id, a):
            if not needs & has:
                go(client, "security", f"{who} without the module", 403, method, path, body)
    for method, path, body in [("GET", "/api/v1/modules", None), ("GET", "/api/v1/schools", None),
                               ("POST", "/api/v1/schools", b.body), ("PUT", f"/api/v1/schools/{a.id}", a.body),
                               ("DELETE", f"/api/v1/schools/{a.id}", None)]:
        go(a.head, "security", "only the IT admin", 403, method, path, body)
    go(a.head, "security", "another school", 403, "GET", f"/api/v1/schools/{b.id}")
    go(a.head, "security", "a school that does not exist looks the same", 403, "GET", "/api/v1/schools/99999999")
    go(a.head, "security", "another school", 403, "GET", f"{b.academics}/subjects/mine")
    # The head of A has every module, and uses the ID of school B in the URL
    for method, path, body, _ in protected_apis(b.id, b):
        go(a.head, "security", "head of another school", (403, 404), method, path, body)
    # The own school in the URL, with the IDs of the other school's records
    for method, path, body, _ in protected_apis(a.id, b):
        if re.search(r"/\d+", path.replace(f"/{a.id}", "", 1)) or method == "POST":
            if path.endswith("/users") or path.endswith("/leave-types") or path.endswith(("/holidays", "/events", "/timings")) \
                    or path.endswith("/types") or path.endswith(f"/school-roles/school/{a.id}"):
                continue
            if "/school-roles/" in path or "/users/" in path or True:
                go(a.head, "security", "own school with the IDs of another school", (400, 403, 404), method, path, body)
    for action, body in (("decision", {"decision": "APPROVED"}), ("cancel", None)):
        go(a.head, "security", "leave of another school", 404, "PATCH", f"/api/v1/hrms/leaves/{b.leave}/{action}", body)
        go(a.nobody, "security", "leave of a colleague", 404, "PATCH", f"/api/v1/hrms/leaves/{a.leave}/{action}", body)
    # Nested IDs of the other school
    x = a.head
    go(x, "security", "role of another school for a user", 400, "PUT", f"/api/v1/users/{a.ids['victim']}",
       update_body(roleIds=[b.roles["Teacher"]]))
    go(x, "security", "supervisor of another school", 400, "PUT", f"/api/v1/users/{a.ids['victim']}",
       update_body(reportingManagerId=b.ids["head"]))
    go(x, "security", "module mapping of another school", 400, "PUT", f"/api/v1/school-roles/{a.roles['Empty']}/modules",
       {"schoolModuleMappingIds": [b.modules["FEE_MGMT"]]})
    go(x, "security", "class of another school for a student", 404, "POST", a.students_path,
       a.student(901, academicMapping={"academicYearId": a.year, "classId": b.classes["A"]}))
    go(x, "security", "class teacher of another school", 404, "POST", a.academics + "/classes",
       a.class_body("Y", classTeacherId=b.ids["teacher"]))
    go(x, "security", "subject teacher of another school", 404, "POST", a.academics + "/subjects",
       {"classIds": [a.classes["A"]], "subjectName": "X", "subjectCode": "X9", "teacherId": b.ids["teacher"]})
    for path in (f"/subjects/{a.subject}/teacher", f"/classes/{a.classes['A']}/class-teacher"):
        go(x, "security", "teacher of another school", 404, "PATCH", a.academics + path, {"teacherId": b.ids["teacher"]})
    go(x, "security", "subjects of a teacher of another school", 404, "GET", f"{a.academics}/subjects/teachers/{b.ids['teacher']}")
    go(x, "security", "fee type of another school", 404, "POST", a.fees + "/structures",
       a.structure("Stolen", fees=[{"feeTypeId": b.types["Exam"], "amount": 1, "dueDate": "2026-06-30"}]))
    go(x, "security", "students of another school in an assignment", 400, "POST", a.fees + "/assignments",
       a.assign([a.students[0], b.students[0]]))
    go(x, "security", "fee of another school in a payment", 404, "POST", a.fees + "/payments",
       a.payment(a.students[0], b.fee_id, 1))
    go(x, "security", "employee of another school in the attendance", 400, "PUT", a.hrms + "/attendance",
       {"date": str(a.work_day), "entries": [{"userId": b.ids["nobody"], "status": "PRESENT"}]})
    go(x, "security", "leave type of another school", 400, "POST", "/api/v1/hrms/me/leaves",
       a.leave_body(a.next_monday(80), leaveTypeId=b.leave_types["Casual leave"]))
    go(x, "security", "leave for an employee of another school", 404, "POST", a.hrms + "/leaves",
       a.leave_body(a.next_monday(80), userId=b.ids["nobody"]))
    guardian = b.head.call("GET", f"{b.students_path}/{b.students[0]}")[1]["guardians"][0]["id"]
    go(x, "security", "guardian of another school's student", 400, "PUT", f"{a.students_path}/{a.students[0]}",
       a.student(1, guardians=[{"id": guardian, "guardianName": "Evil", "relationship": "FATHER",
                                "mobile": "9876500001", "isPrimaryContact": True}]))


def escalation(root, a):
    print("\nPrivilege escalation")
    o, u = a.office, "/api/v1/users"
    go(o, "security", "own roles", 403, "PUT", f"{u}/{a.ids['office']}", update_body(roleIds=[a.roles["Super Admin"]]))
    go(o, "security", "give the Super Admin role", 403, "PUT", f"{u}/{a.ids['nobody']}", update_body(roleIds=[a.roles["Super Admin"]]))
    go(o, "security", "create a Super Admin", 403, "POST", u, person("sa." + TAG, "Evil", a.roles["Super Admin"]))
    go(o, "security", "take the roles of the Super Admin", 403, "PUT", f"{u}/{a.ids['head']}", update_body(roleIds=[]))
    for method, path in (("PATCH", "/block"), ("DELETE", "")):
        go(o, "security", "block or delete the Super Admin", 403, method, f"{u}/{a.ids['head']}{path}")
        go(o, "security", "block or delete oneself", 400, method, f"{u}/{a.ids['office']}{path}")
        go(o, "security", "block or delete the IT admin", 404, method, f"{u}/1{path}")
    go(o, "security", "read the IT admin", 404, "GET", f"{u}/1")
    go(a.head, "security", "rename a role to Super Admin", 409, "PUT",
       f"/api/v1/school-roles/school/{a.id}/{a.roles['Empty']}", {"roleName": " super  ADMIN ", "status": "ACTIVE"})
    go(a.head, "security", "the head creates a Super Admin role", 403, "POST", f"/api/v1/school-roles/school/{a.id}", {"roleName": "Super Admin"})
    go(a.teacher, "security", "decide the own leave", 403, "PATCH", f"/api/v1/hrms/leaves/{a.leave}/decision", {"decision": "APPROVED"})


# --------------------------------------------------------------- login, tokens, blocked and deleted
def tokens(root, a):
    print("\nLogin, tokens, blocked and deleted users")
    u = "/api/v1/users"
    record("POST /api/auth/login", "negative", "wrong password", 401, login(a.names["nobody"], "wrong-password-1").status)
    record("POST /api/auth/login", "negative", "unknown user", 401, login("no.such.user." + TAG, "wrong-password-1").status)
    one, two = login(a.names["nobody"], "wrong-password-1"), login("no.such.user." + TAG, "wrong-password-1")
    record("POST /api/auth/login", "security", "same answer for a wrong password and an unknown user",
           one.answer["message"], two.answer["message"])
    c = Client()
    record("POST /api/auth/login", "security", "without a CSRF token", 403,
           c.call("POST", "/api/auth/login", {"username": "root", "password": "x"})[0])
    record("GET /api/auth/csrf", "positive", "CSRF token without a login", 200, Client().call("GET", "/api/auth/csrf")[0])
    good = login(a.names["victim"])
    record("POST /api/auth/login", "positive", "correct password", 200, good.status)
    head, payload, sign = good.token.split(".")
    claims = json.loads(base64.urlsafe_b64decode(payload + "=="))
    fake = base64.urlsafe_b64encode(json.dumps({**claims, "sub": "1", "username": "root", "schoolId": None}).encode()).decode().rstrip("=")
    none = base64.urlsafe_b64encode(b'{"alg":"none"}').decode().rstrip("=")
    for name, token in (("changed payload", f"{head}.{fake}.{sign}"), ("alg none", f"{none}.{fake}."),
                        ("garbage", "abc"), ("empty", " "), ("no signature", f"{head}.{payload}.")):
        c = Client(); c.token = token
        go(c, "security", f"token with {name}", 401, "GET", "/api/v1/users/me")
    device = next((k.value for k in jar(good) if k.name == "known_device"), None)
    c = Client(); c.token = device
    go(c, "security", "device cookie used as access token", 401, "GET", "/api/v1/users/me")
    # Refresh and rotation
    old = refresh_cookie(good)
    record("POST /api/auth/refresh", "security", "without a CSRF token", 403, good.call("POST", "/api/auth/refresh")[0])
    status, answer = good.call("POST", "/api/auth/refresh", None, good.csrf)
    record("POST /api/auth/refresh", "positive", "new access token", 200, status)
    record("POST /api/auth/refresh", "positive", "the refresh token was replaced", True, refresh_cookie(good) != old)
    record("POST /api/auth/refresh", "security", "the refresh token is not in the body", False, refresh_cookie(good) in json.dumps(answer))
    good.token = answer["accessToken"]
    record("POST /api/auth/refresh", "security", "the replaced token is refused", 401, raw_refresh(good.csrf, old)[0])
    for name, value in (("missing", None), ("garbage", "x" * 43), ("injection", "' OR 1=1 --")):
        record("POST /api/auth/refresh", "negative", f"{name} token", 401, raw_refresh(good.csrf, value)[0])
    now = refresh_cookie(good)
    race = parallel([lambda: raw_refresh(good.csrf, now)[0]] * 8)
    record("POST /api/auth/refresh", "concurrent", "8 parallel refreshes with one token: one works", 1, race.count(200))
    if a.reuse_detection:
        victim = login(a.names["victim"])
        stolen = refresh_cookie(victim)
        victim.token = victim.call("POST", "/api/auth/refresh", None, victim.csrf)[1]["accessToken"]
        sql(f"UPDATE refresh_tokens SET rotated_at = rotated_at - INTERVAL 5 MINUTE WHERE user_id = {a.ids['victim']}")
        record("POST /api/auth/refresh", "security", "a replaced token used again later is refused", 401, raw_refresh(victim.csrf, stolen)[0])
        go(victim, "security", "and ends the whole session", 401, "GET", "/api/v1/users/me")
    # Logout
    c = login(a.names["victim"]); t = refresh_cookie(c)
    record("POST /api/auth/logout", "positive", "logout", 204, c.call("POST", "/api/auth/logout", None, c.csrf)[0])
    go(c, "security", "access token after logout", 401, "GET", "/api/v1/users/me")
    record("POST /api/auth/logout", "security", "refresh token after logout", 401, raw_refresh(c.csrf, t)[0])
    c = login(a.names["victim"])
    go(c, "positive", "logout everywhere", 204, "POST", "/api/auth/logout-all")
    go(c, "security", "access token after logout everywhere", 401, "GET", "/api/auth/me")
    again = login(a.names["victim"])
    go(c, "security", "old access token after a new login", 401, "GET", "/api/auth/me")
    go(again, "positive", "current user", 200, "GET", "/api/auth/me")
    # Password
    me = u + "/me/password"
    go(again, "negative", "wrong current password", 400, "PUT", me, {"currentPassword": "nope", "newPassword": "Changed@123456"})
    go(again, "negative", "too short", 400, "PUT", me, {"currentPassword": P, "newPassword": "short"})
    go(again, "negative", "same password", 400, "PUT", me, {"currentPassword": P, "newPassword": P})
    go(again, "boundary", "more than 72 bytes", 400, "PUT", me, {"currentPassword": P, "newPassword": "é" * 40})
    go(again, "boundary", "very long current password", 400, "PUT", me, {"currentPassword": "x" * 5000, "newPassword": "Changed@123456"})
    t = refresh_cookie(again)
    go(again, "positive", "change password", 200, "PUT", me, {"currentPassword": P, "newPassword": "Changed@123456"})
    go(again, "security", "access token after a password change", 401, "GET", "/api/auth/me")
    record("PUT /api/v1/users/me/password", "security", "refresh token after a password change", 401, raw_refresh(again.csrf, t)[0])
    record("POST /api/auth/login", "security", "old password", 401, login(a.names["victim"]).status)
    # Block, unblock, delete
    v = f"{u}/{a.ids['victim']}"
    c = login(a.names["victim"], "Changed@123456"); t = refresh_cookie(c)
    go(a.office, "positive", "block", 200, "PATCH", v + "/block")
    go(a.office, "negative", "block twice", 409, "PATCH", v + "/block")
    go(c, "security", "access token of a blocked user", 401, "GET", "/api/v1/users/me")
    record("POST /api/auth/refresh", "security", "refresh token of a blocked user", 401, raw_refresh(c.csrf, t)[0])
    record("POST /api/auth/login", "security", "login of a blocked user", 401, login(a.names["victim"], "Changed@123456").status)
    go(a.office, "positive", "unblock", 200, "PATCH", v + "/unblock")
    go(a.office, "negative", "unblock twice", 409, "PATCH", v + "/unblock")
    go(c, "security", "old access token after unblock", 401, "GET", "/api/v1/users/me")
    record("POST /api/auth/refresh", "security", "old refresh token after unblock", 401, raw_refresh(c.csrf, t)[0])
    c = login(a.names["victim"], "Changed@123456"); t = refresh_cookie(c)
    go(a.office, "positive", "delete", 204, "DELETE", v)
    go(a.office, "negative", "delete twice", 404, "DELETE", v)
    go(a.office, "negative", "read a deleted user", 404, "GET", v)
    go(c, "security", "access token of a deleted user", 401, "GET", "/api/v1/users/me")
    record("POST /api/auth/refresh", "security", "refresh token of a deleted user", 401, raw_refresh(c.csrf, t)[0])
    record("POST /api/auth/login", "security", "login of a deleted user", 401, login(a.names["victim"], "Changed@123456").status)
    go(a.head, "positive", "the same username again", 200, "POST", u, person(a.names["victim"], "Victim", a.roles["Teacher"]))
    # Role changes work at once, without a new login
    c = login(a.names["victim"])
    go(c, "positive", "teacher sees students", 200, "GET", a.students_path)
    go(a.head, "positive", "make the role inactive", 200, "PUT", f"/api/v1/school-roles/school/{a.id}/{a.roles['Teacher']}", {"roleName": "Teacher", "status": "INACTIVE"})
    go(c, "security", "inactive role", 403, "GET", a.students_path)
    go(a.head, "positive", "active again", 200, "PUT", f"/api/v1/school-roles/school/{a.id}/{a.roles['Teacher']}", {"roleName": "Teacher", "status": "ACTIVE"})
    sql(f"UPDATE school_module_mapping SET status = 'INACTIVE' WHERE id = {a.modules['STUDENT_MGMT']}")
    go(c, "security", "module no longer purchased", 403, "GET", a.students_path)
    sql(f"UPDATE school_module_mapping SET status = 'ACTIVE' WHERE id = {a.modules['STUDENT_MGMT']}")
    # The school itself
    for name, change in (("inactive", {"status": "INACTIVE"}), ("expired", {"activationEndDate": str(TODAY - timedelta(days=1))}),
                         ("not started", {"activationStartDate": str(TODAY + timedelta(days=1))})):
        go(root, "positive", "update school", 200, "PUT", f"/api/v1/schools/{a.id}", {**a.body, **change})
        go(c, "security", f"access token, school {name}", 401, "GET", "/api/v1/users/me")
        record("POST /api/auth/login", "security", f"login, school {name}", 401, login(a.names["victim"]).status)
        record("POST /api/auth/refresh", "security", f"refresh, school {name}", 401, raw_refresh(c.csrf, refresh_cookie(c))[0])
    go(root, "positive", "update school", 200, "PUT", f"/api/v1/schools/{a.id}", a.body)
    c = login(a.names["victim"])
    record("POST /api/auth/login", "boundary", "school active again", 200, c.status)
    status, _ = Client().call("POST", "/api/auth/register", {"firstName": "a", "lastName": "b", "username": "evil" + TAG, "password": "Password@12345"})
    record("POST /api/auth/register", "security", "without the secret", 403, status)


def jar(client):
    return next(h for h in client.http.handlers if hasattr(h, "cookiejar")).cookiejar


def refresh_cookie(client):
    return next((c.value for c in jar(client) if c.name == "refresh_token"), None)


def raw_refresh(csrf, token):
    name, value = next(iter(csrf.items()))
    cookies = f"XSRF-TOKEN={value}" + (f"; refresh_token={token}" if token else "")
    return Client().call("POST", "/api/auth/refresh", None, {name: value, "Cookie": cookies})


# --------------------------------------------------------------- values
def values(root, a):
    print("\nWrong, missing and extreme values")
    h, u, s = a.head, "/api/v1/users", a.students_path
    bad = "x'); DROP TABLE users; --"
    new = person("ok." + TAG, "Ok", a.roles["Empty"])
    for name, change in (("no first name", {"firstName": " "}), ("password too short", {"password": "short"}),
                         ("password over 72 bytes", {"password": "é" * 40}), ("gender not given", {"gender": None}),
                         ("unknown gender", {"gender": "ROBOT"}), ("wrong mobile", {"mobile": "abc"}),
                         ("wrong email", {"email": "nope"}), ("birth date in the future", {"dateOfBirth": "2999-01-01"}),
                         ("name of 101 characters", {"firstName": "x" * 101}), ("role that does not exist", {"roleIds": [99999999]}),
                         ("negative role", {"roleIds": [-1]}), ("role as text", {"roleIds": ["abc"]}),
                         ("supervisor that does not exist", {"reportingManagerId": 99999999}),
                         ("relieving before joining", {"joiningDate": "2026-02-01", "relievingDate": "2026-01-01"}),
                         ("date of year 0026", {"joiningDate": "0026-01-01"}), ("31 February", {"joiningDate": "2026-02-31"})):
        go(h, "negative", name, 400, "POST", u, {**new, **change})
    go(h, "boundary", "names of 100 characters", 201, "POST", u, {**new, "username": ("b" + TAG).ljust(100, "x"), "firstName": "x" * 100})
    go(h, "security", "SQL in a field is only text", 201, "POST", u, {**new, "username": "sql" + TAG + bad[:60], "firstName": bad, "department": bad})
    go(h, "negative", "username already exists", 409, "POST", u, {**new, "username": a.names["teacher"]})
    go(h, "negative", "username already exists, other capitals", 409, "POST", u, {**new, "username": a.names["teacher"].upper()})
    for name, path, expected in (("page -1", "?page=-1", 400), ("size 0", "?size=0", 400), ("size 101", "?size=101", 400),
                                 ("size 100", "?size=100", 200), ("page as text", "?page=abc", 400), ("a page after the last", "?page=9999", 200)):
        for path_ in (f"{u}/school/{a.id}", s, f"{a.fees}/students", f"{a.fees}/payments", f"{a.hrms}/leaves",
                      f"{a.hrms}/leave-balances", f"{a.hrms}/attendance/report", "/api/v1/hrms/me/leaves", "/api/v1/hrms/approvals"):
            go(h, "boundary", name, expected, "GET", path_ + path)
        go(root, "boundary", name, expected, "GET", "/api/v1/schools" + path)
    go(root, "negative", "sort by an unknown field", 400, "GET", "/api/v1/schools?sortBy=nope")
    go(root, "security", "SQL in the sort field", 400, "GET", "/api/v1/schools?sortBy=id;DROP%20TABLE%20users")
    for path in (f"{u}/abc", f"{u}/0", s + "/abc", s + "/0", "/api/v1/schools/abc", f"{a.fees}/students/0", f"{a.fees}/structures/0/students",
                 f"{u}/99999999999999999999"):
        go(root, "negative", "ID that is not a valid number", 400, "GET", path)
    for path in (f"{u}/99999999", s + "/99999999", f"{a.fees}/students/99999999", f"{a.fees}/structures/99999999/students",
                 f"/api/v1/school-roles/school/{a.id}/99999999", "/api/v1/school-roles/99999999/modules",
                 f"{a.academics}/classes?yearId=99999999", f"{a.academics}/options?yearId=99999999", f"{a.academics}/summary?yearId=99999999"):
        go(h, "negative", "ID that does not exist", 404, "GET", path)
    for path in ("/api/v1/schools/99999999", "/api/v1/school-modules/99999999", "/api/v1/school-roles/school/99999999", f"{u}/school/99999999",
                 "/api/v1/academics/school/99999999/years", "/api/v1/academics/school/99999999/classes",
                 "/api/v1/academics/school/99999999/subjects/teachers", "/api/v1/students/school/99999999",
                 "/api/v1/fees/school/99999999/types", "/api/v1/fees/school/99999999/students", "/api/v1/fees/school/99999999/payments",
                 "/api/v1/hrms/school/99999999/settings", "/api/v1/hrms/school/99999999/attendance"):
        go(root, "negative", "school that does not exist", 404, "GET", path)
    go(h, "negative", "wrong HTTP method", 405, "DELETE", s)
    go(h, "negative", "address that does not exist", 404, "GET", "/api/v1/nothing")
    go(h, "negative", "no body", 400, "POST", s)
    status, _ = h.call("POST", s, None, {"Content-Type": "text/plain"})
    record(f"POST {template(s)}", "negative", "wrong content type", (400, 415), status)
    # School
    for name, change in (("end before start", {"activationEndDate": "2000-01-01"}), ("no email", {"email": ""}),
                         ("wrong status", {"status": "MAYBE"}), ("no name", {"schoolName": None})):
        go(root, "negative", name, 400, "POST", "/api/v1/schools", {**a.body, "email": f"n{TAG}@example.com", **change})
    go(root, "negative", "email in use", 409, "POST", "/api/v1/schools", a.body)
    go(root, "negative", "update a school that does not exist", 404, "PUT", "/api/v1/schools/99999999", a.body)
    go(root, "negative", "delete a school that does not exist", 404, "DELETE", "/api/v1/schools/99999999")
    # Roles
    r = f"/api/v1/school-roles/school/{a.id}"
    go(h, "negative", "role name already used", 409, "POST", r, {"roleName": " teacher "})
    go(h, "negative", "empty role name", 400, "POST", r, {"roleName": " "})
    go(h, "boundary", "role name of 151 characters", 400, "POST", r, {"roleName": "x" * 151})
    go(h, "negative", "unknown role status", 400, "PUT", f"{r}/{a.roles['Empty']}", {"roleName": "Empty", "status": "GONE"})
    go(h, "negative", "role that does not exist", 404, "PUT", f"{r}/99999999", {"roleName": "New one", "status": "ACTIVE"})
    go(h, "negative", "module list missing", 400, "PUT", f"/api/v1/school-roles/{a.roles['Empty']}/modules", {})
    go(h, "positive", "take all modules away", 200, "PUT", f"/api/v1/school-roles/{a.roles['Empty']}/modules", {"schoolModuleMappingIds": []})
    # Classes and subjects
    c, b = a.academics + "/classes", a.academics + "/subjects"
    go(h, "negative", "class already exists", 409, "POST", c, a.class_body(" a "))
    go(h, "negative", "row without a section next to sections", 409, "POST", c, a.class_body(None))
    go(h, "negative", "archived year", 409, "POST", c, a.class_body("C", academicYearId=a.old_year))
    go(h, "boundary", "capacity 0", 400, "POST", c, a.class_body("C", sectionCapacity=0))
    go(h, "boundary", "capacity 1001", 400, "POST", c, a.class_body("C", sectionCapacity=1001))
    go(h, "negative", "year that does not exist", 404, "POST", c, a.class_body("C", academicYearId=99999999))
    go(h, "negative", "class that does not exist", 404, "PUT", f"{c}/99999999", {**a.class_body("C"), "status": "ACTIVE"})
    subject = {"classIds": [a.classes["A"]], "subjectName": "Maths", "subjectCode": "MAT"}
    go(h, "negative", "subject code already used", 409, "POST", b, subject)
    go(h, "negative", "no class", 400, "POST", b, {**subject, "classIds": []})
    go(h, "negative", "class that does not exist", 404, "POST", b, {**subject, "classIds": [99999999], "subjectCode": "N"})
    go(h, "negative", "subject that does not exist", 404, "PUT", f"{b}/99999999", {"subjectName": "X", "subjectCode": "X", "status": "ACTIVE"})
    # Students
    one = {"guardianName": "A", "relationship": "FATHER", "mobile": "9876500001", "isPrimaryContact": True}
    before = sql(f"SELECT COUNT(*) FROM students WHERE school_id = {a.id}")
    for name, change, expected in (
            ("admission number already used", {"admissionNumber": "adm-1"}, 409), ("no guardian", {"guardians": []}, 400),
            ("two primary contacts", {"guardians": [one, one]}, 400), ("6 guardians", {"guardians": [one] + [{**one, "isPrimaryContact": False}] * 5}, 400),
            ("admission before birth", {"admissionDate": "2010-01-01"}, 400), ("no class", {"academicMapping": None}, 400),
            ("born in the future", {"dateOfBirth": "2999-01-01"}, 400), ("unknown blood group", {"bloodGroup": "Z"}, 400),
            ("roll number already used", {"academicMapping": {"academicYearId": a.year, "classId": a.classes["A"], "rollNumber": "1"}}, 409),
            ("class that does not exist", {"academicMapping": {"academicYearId": a.year, "classId": 99999999}}, 404),
            ("archived year", {"academicMapping": {"academicYearId": a.old_year, "classId": a.classes["A"]}}, (404, 409))):
        go(h, "negative", name, expected, "POST", s, a.student(700, **change))
    record(f"POST {template(s)}", "consistency", "a refused registration leaves no student behind", before,
           sql(f"SELECT COUNT(*) FROM students WHERE school_id = {a.id}"))
    five = go(h, "boundary", "5 guardians and the longest values", 201, "POST", s, a.student(
        701, admissionNumber="L" * 50, firstName="x" * 100, address="y" * 500, guardians=[one] + [{**one, "isPrimaryContact": False}] * 4))
    text = "O'Brien \"%_!\\ {} [] 😀 मराठी"
    go(h, "security", "special characters", 201, "POST", s, a.student(702, firstName=text, guardians=[{**one, "guardianName": text}]))
    found = go(h, "security", "search with special characters", 200, "GET", s + "?search=" + __import__("urllib.parse", fromlist=["x"]).quote("%_!\\"))
    record(f"GET {template(s)}", "security", "% and _ are normal characters in the search", 1, found["totalElements"])
    record(f"GET {template(s)}", "consistency", "the special characters came back unchanged", text, found["content"][0]["firstName"])
    go(h, "security", "SQL in the search", 200, "GET", s + "?search=%27%20OR%201%3D1%20--%20")
    go(h, "boundary", "search of 101 characters", 400, "GET", s + "?search=" + "x" * 101)
    go(h, "negative", "unknown status filter", 400, "GET", s + "?status=GONE")
    go(h, "negative", "unknown status", 400, "PATCH", f"{s}/{a.students[0]}/status", {"status": "GONE"})
    # Fees
    f = a.fees
    go(h, "negative", "fee name already used", 409, "POST", f + "/types", {"feeName": "tuition", "chargeFrequency": "YEARLY"})
    go(h, "negative", "fee in use cannot be inactive", 409, "PUT", f"{f}/types/{a.types['Exam']}", {"feeName": "Exam", "chargeFrequency": "SEMESTER", "status": "INACTIVE"})
    go(h, "negative", "frequency after charging", 409, "PUT", f"{f}/types/{a.types['Exam']}", {"feeName": "Exam", "chargeFrequency": "YEARLY", "status": "ACTIVE"})
    go(h, "negative", "structure name already used", 409, "POST", f + "/structures", a.structure("regular"))
    row = {"feeTypeId": a.types["Exam"], "amount": 5, "dueDate": "2026-06-30"}
    for name, fees in (("amount 0", [{**row, "amount": 0}]), ("negative amount", [{**row, "amount": -5}]), ("3 decimals", [{**row, "amount": 1.005}]),
                       ("9 digits", [{**row, "amount": 123456789}]), ("same fee twice", [row, row]), ("no fees", [])):
        go(h, "boundary", name, 400, "POST", f + "/structures", a.structure("N", fees=fees))
    go(h, "negative", "structure of another year", 400, "POST", f + "/assignments", a.assign(a.students[:1], academicYearId=a.old_year))
    go(h, "negative", "nobody selected", 400, "POST", f + "/assignments", a.assign([]))
    go(h, "boundary", "2001 students", 400, "POST", f + "/assignments", a.assign(list(range(1, 2002))))
    pay = f + "/payments"
    student = a.students[1]
    fee = a.account(student)["fees"][0]
    go(h, "negative", "more than the balance", 409, "POST", pay, a.payment(student, fee["id"], fee["amount"] + 1))
    go(h, "negative", "payment date in the future", 400, "POST", pay, a.payment(student, fee["id"], 1, paymentDate=str(TODAY + timedelta(days=2))))
    go(h, "negative", "amount 0", 400, "POST", pay, a.payment(student, fee["id"], 0))
    go(h, "negative", "fee of another student", 404, "POST", pay, a.payment(a.students[2], fee["id"], 1))
    go(h, "negative", "same fee twice", 400, "POST", pay, a.payment(student, 1, 1, items=[{"studentFeeId": fee["id"], "amount": 1}] * 2))
    other = a.account(student)["fees"][1]
    before = sql(f"SELECT SUM(paid_amount), (SELECT COUNT(*) FROM fee_payments WHERE school_id = {a.id}) FROM student_fees WHERE school_id = {a.id}")
    go(h, "negative", "second fee too high", 409, "POST", pay, a.payment(student, 1, 1, items=[
        {"studentFeeId": fee["id"], "amount": 1}, {"studentFeeId": other["id"], "amount": 99999}]))
    record(f"POST {template(pay)}", "consistency", "a refused payment is rolled back completely", before,
           sql(f"SELECT SUM(paid_amount), (SELECT COUNT(*) FROM fee_payments WHERE school_id = {a.id}) FROM student_fees WHERE school_id = {a.id}"))
    paid = go(h, "positive", "part payment", 201, "POST", pay, a.payment(student, fee["id"], 100.25))
    go(h, "positive", "the exact rest", 201, "POST", pay, a.payment(student, fee["id"], round(fee["amount"] - 100.25, 2)))
    go(h, "negative", "fully paid", 409, "POST", pay, a.payment(student, fee["id"], 0.01))
    sf = f"{f}/student-fees/{fee['id']}"
    go(h, "negative", "less than already paid", 409, "PUT", sf, {"amount": 1, "dueDate": "2026-06-30", "status": "ACTIVE", "note": "x"})
    go(h, "negative", "cancel a paid fee", 409, "PUT", sf, {"amount": fee["amount"], "dueDate": "2026-06-30", "status": "CANCELLED", "note": "x"})
    go(h, "negative", "discount without a reason", 400, "PUT", f"{f}/student-fees/{other['id']}", {"amount": 1, "dueDate": "2026-06-30", "status": "ACTIVE"})
    # HRMS
    m, hr = "/api/v1/hrms/me/leaves", a.hrms
    t = a.teacher
    for name, body, expected in (
            ("end before start", a.leave_body(a.next_monday(90), a.next_monday(80)), 400), ("no reason", a.leave_body(a.next_monday(90), reason=" "), 400),
            ("same dates again", a.leave_body(a.next_monday(130)), 409), ("more than the balance", a.leave_body(a.next_monday(92), a.next_monday(92) + timedelta(days=18)), (400, 409)),
            ("only on a Sunday", a.leave_body(a.next_monday(90) + timedelta(days=6)), 400), ("60 days back", a.leave_body(TODAY - timedelta(days=60)), 400),
            ("two years ahead", a.leave_body(TODAY + timedelta(days=700)), 400), ("half day over two days", a.leave_body(a.next_monday(90), a.next_monday(90) + timedelta(days=1), halfDay=True), 400),
            ("leave type that does not exist", a.leave_body(a.next_monday(90), leaveTypeId=99999999), 400)):
        go(t, "negative", name, expected, "POST", m, body)
    go(h, "negative", "leave type already exists", 409, "POST", hr + "/leave-types", a.leave_type(" casual  LEAVE ", 1))
    go(h, "boundary", "0 days per year", 400, "POST", hr + "/leave-types", a.leave_type("Z", 0))
    go(h, "negative", "leave type that does not exist", 404, "PUT", hr + "/leave-types/99999999", {**a.leave_type("Z", 1), "status": "ACTIVE"})
    go(h, "negative", "7 weekly offs", 400, "PUT", hr + "/settings", {"weeklyOffs": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"], "leaveYearStartMonth": 4})
    go(h, "boundary", "month 13", 400, "PUT", hr + "/settings", {"weeklyOffs": ["SUNDAY"], "leaveYearStartMonth": 13})
    go(h, "negative", "same holiday again", 409, "POST", hr + "/holidays", {"holidayName": "X", "startDate": str(a.next_monday(60))})
    go(h, "boundary", "holiday of 102 days", 400, "POST", hr + "/holidays", {"holidayName": "X", "startDate": "2027-01-01", "endDate": "2027-04-13"})
    go(h, "negative", "holiday that does not exist", 404, "DELETE", hr + "/holidays/99999999")
    att = hr + "/attendance"
    go(h, "negative", "attendance tomorrow", 400, "PUT", att, {"date": str(TODAY + timedelta(days=2)), "entries": [{"userId": a.ids["nobody"], "status": "PRESENT"}]})
    sunday = TODAY - timedelta(days=(TODAY.weekday() + 1) % 7 or 7)
    go(h, "negative", "attendance on a weekly off", 409, "PUT", att, {"date": str(sunday), "entries": [{"userId": a.ids["nobody"], "status": "PRESENT"}]})
    go(h, "negative", "nobody marked", 400, "PUT", att, {"date": str(a.work_day), "entries": []})
    go(h, "negative", "employee twice", 400, "PUT", att, {"date": str(a.work_day), "entries": [{"userId": a.ids["nobody"], "status": "PRESENT"}] * 2})
    go(h, "negative", "report of a future month", 400, "GET", att + "/report?month=2999-01")
    go(h, "negative", "wrong month", 400, "GET", att + "/report?month=abc")
    go(h, "negative", "leave that does not exist", 404, "PATCH", "/api/v1/hrms/leaves/99999999/decision", {"decision": "APPROVED"})
    go(h, "negative", "reject without a note", 400, "PATCH", f"/api/v1/hrms/leaves/{a.leave}/decision", {"decision": "REJECTED"})


# --------------------------------------------------------------- complete flows
def flows(root, a):
    print("\nPositive flows, and the database calls of every API")
    h, u = a.head, "/api/v1/users"
    # Every protected API once with success; these also give the counts
    for client, method, path, body, status in [
        (h, "GET", "/api/v1/users/me", None, 200), (h, "GET", "/api/auth/me", None, 200),
        (root, "GET", "/api/v1/modules", None, 200), (root, "GET", "/api/v1/schools", None, 200),
        (h, "GET", f"/api/v1/schools/{a.id}", None, 200),
        (h, "GET", f"{a.academics}/subjects/mine", None, 200),
        (a.teacher, "GET", "/api/v1/hrms/me/leave-balance", None, 200), (a.teacher, "GET", "/api/v1/hrms/me/leaves", None, 200),
        (a.teacher, "GET", "/api/v1/hrms/me/attendance", None, 200), (h, "GET", "/api/v1/hrms/approvals", None, 200)]:
        go(client, "positive", "normal use", status, method, path, body)
        count(client, method, path, body)
    for method, path, body, _ in protected_apis(a.id, a):
        if path.endswith("/block") or path.endswith("/unblock") or method == "DELETE" and "/users/" in path:
            continue
        # timetable() has already used these, and a second time would be a clash
        if "/timetable/" in path and method != "GET":
            continue
        # exams() has already used these: they need an exam that is locked, or not open yet
        if "/exams/" in path and (method != "GET" or path.endswith(("/results", "/report-card"))):
            continue
        # promotion() has already used these, and an approval would move the students away
        if "/promotions/" in path and method != "GET":
            continue
        if method == "PUT" and path.endswith(f"/{a.roles['Empty']}"):
            body = {"roleName": "Empty", "status": "ACTIVE"}
        if method == "POST" and path == u:
            body = {**body, "username": "flow." + TAG}
        go(h, "positive", "normal use", (200, 201, 204), method, path, body)
    victim = f"{u}/{a.ids['victim']}"
    # Second time with new values, only to count
    again = {(m, template(p)): (m, p, b) for m, p, b, _ in protected_apis(a.id, a)}
    changes = {
        ("POST", u): {"username": "count." + TAG}, ("POST", f"/api/v1/school-roles/school/{{id}}"): {"roleName": "Count"},
        ("PUT", "/api/v1/school-roles/school/{id}/{id}"): {"roleName": "Empty"},
        ("PUT", "/api/v1/school-roles/{id}/modules"): {"schoolModuleMappingIds": [a.modules["LIBRARY"]]},
        ("PUT", "/api/v1/users/{id}"): {"roleIds": [a.roles["Teacher"], a.roles["Empty"]]},
        ("POST", "/api/v1/academics/school/{id}/classes"): {"sectionName": "Q"},
        ("POST", "/api/v1/academics/school/{id}/subjects"): {"subjectCode": "Q"},
        ("POST", "/api/v1/students/school/{id}"): {"admissionNumber": "Q", "academicMapping": {"academicYearId": a.year, "classId": a.classes["A"], "rollNumber": "Q"}},
        ("POST", "/api/v1/fees/school/{id}/types"): {"feeName": "Q"}, ("POST", "/api/v1/fees/school/{id}/structures"): {"structureName": "Q"},
        ("POST", "/api/v1/fees/school/{id}/assignments"): {"studentIds": a.students[3:5]},
        ("POST", "/api/v1/hrms/school/{id}/leave-types"): {"typeName": "Q"},
        ("POST", "/api/v1/hrms/school/{id}/holidays"): {"startDate": str(a.next_monday(110))},
        ("POST", "/api/v1/hrms/school/{id}/leaves"): {"startDate": str(a.next_monday(100)), "endDate": str(a.next_monday(100))}}
    if LOG:
        for key, (method, path, body) in again.items():
            if "block" in path or method == "DELETE":
                continue
            count(h, method, path, {**body, **changes.get(key, {})} if body is not None else None)
        count(a.teacher, "POST", "/api/v1/hrms/me/leaves", a.leave_body(a.next_monday(50)))
        go(h, "positive", "a holiday to delete", 201, "POST", a.hrms + "/holidays", {"holidayName": "D", "startDate": str(a.next_monday(120))})
        extra = h.call("GET", f"{a.hrms}/holidays?from={a.next_monday(120)}&to={a.next_monday(120)}")[1][0]["id"]
        count(h, "DELETE", f"{a.hrms}/holidays/{extra}")
        for method, path in (("PATCH", victim + "/block"), ("PATCH", victim + "/unblock"), ("DELETE", victim)):
            count(h, method, path)
        go(h, "positive", "back again", 200, "POST", u, person(a.names["victim"], "Victim", a.roles["Teacher"]))
        count(root, "POST", "/api/v1/schools", {**a.body, "email": f"count{TAG}@example.com"})
        last = root.call("GET", "/api/v1/schools?size=1")[1]["content"][0]
        count(root, "PUT", f"/api/v1/schools/{last['id']}", {**a.body, "email": f"count{TAG}@example.com"})
        count(root, "DELETE", f"/api/v1/schools/{last['id']}")
        c = login(a.names["victim"])
        _, csrf = c.call("GET", "/api/auth/csrf")
        original = c.call
        c.call = lambda m, p, b=None, hd=None: original(m, p, b, {csrf["headerName"]: csrf["token"]})
        count(c, "POST", "/api/auth/login", {"username": a.names["victim"], "password": P})
        count(c, "POST", "/api/auth/refresh")
        c.call = original
        c = login(a.names["victim"])
        c.call = lambda m, p, b=None, hd=None, call=c.call: call(m, p, b, c.csrf)
        count(c, "POST", "/api/auth/logout")
        c = login(a.names["victim"])
        count(c, "PUT", "/api/v1/users/me/password", {"currentPassword": P, "newPassword": "Counting@12345"})
        c = login(a.names["victim"], "Counting@12345")
        count(c, "POST", "/api/auth/logout-all")
        go(h, "positive", "delete", 204, "DELETE", victim)
        go(h, "positive", "back again", 200, "POST", u, person(a.names["victim"], "Victim", a.roles["Teacher"]))
    # Leave: the balance goes down, comes back, and maternity needs two approvals
    d = f"/api/v1/hrms/leaves/{a.leave}"
    go(h, "positive", "the manager sees the request", 200, "GET", "/api/v1/hrms/approvals")
    go(h, "positive", "approve", 200, "PATCH", d + "/decision", {"decision": "APPROVED"})
    if LOG:
        extra = a.teacher.call("POST", "/api/v1/hrms/me/leaves", a.leave_body(a.next_monday(67)))[1]["id"]
        count(h, "PATCH", f"/api/v1/hrms/leaves/{extra}/decision", {"decision": "APPROVED"})
        count(h, "PATCH", f"/api/v1/hrms/leaves/{extra}/cancel")
    go(h, "negative", "decide twice", 409, "PATCH", d + "/decision", {"decision": "REJECTED", "note": "late"})
    go(a.teacher, "positive", "cancel the own future leave", 200, "PATCH", d + "/cancel")
    go(a.teacher, "negative", "cancel twice", 409, "PATCH", d + "/cancel")
    leave = go(a.teacher, "positive", "long leave", 201, "POST", "/api/v1/hrms/me/leaves",
               a.leave_body(a.next_monday(130), a.next_monday(130) + timedelta(days=13), leaveTypeId=a.leave_types["Maternity"]))
    record("POST /api/v1/hrms/me/leaves", "consistency", "a long leave counts Sundays", 14.0, float(leave["days"]))
    # Money adds up
    total = sql(f"SELECT SUM(sf.paid_amount) = (SELECT SUM(amount) FROM fee_payments WHERE school_id = {a.id}) FROM student_fees sf WHERE sf.school_id = {a.id}")
    record("POST /api/v1/fees/school/{id}/payments", "consistency", "paid amounts equal the payments", "1", total)


# --------------------------------------------------------------- attendance by the class teacher
def attendance(root, a, b):
    """Own classes in both schools, so that the other checks cannot disturb it."""
    print("\nStudent attendance: only the class teacher, only their class")
    def new_class(s, section, teacher, name="Roll call"):
        go(s.head, "positive", "a class with a class teacher", 201, "POST", s.academics + "/classes",
           s.class_body(section, className=name, classTeacherId=s.ids[teacher]))
        return int(sql(f"SELECT id FROM school_classes WHERE school_id = {s.id} AND class_name = '{name}' AND section_name = '{section}'"))
    def new_student(s, tag, klass, roll=None):
        return go(s.head, "positive", "a student for the class", 201, "POST", s.students_path, s.student(
            tag, firstName="Roll", academicMapping={"academicYearId": s.year, "classId": klass, "rollNumber": roll}))["id"]
    mine, other, foreign = new_class(a, "A", "nobody"), new_class(a, "B", "office"), new_class(b, "A", "nobody")
    ids = [new_student(a, f"RC-{n}", mine, str(n)) for n in (10, 9, 2, 1)][::-1]
    rest = [new_student(a, f"RC-B{n}", other, str(n)) for n in (1, 2)]
    strangers = [new_student(b, "RC-1", foreign, "1")]
    for s in (a, b):
        # On a Sunday the checks below would only get "day off"
        off = "MONDAY" if TODAY.weekday() == 6 else "SUNDAY"
        go(s.head, "positive", "weekly off that is not today", 200, "PUT", s.hrms + "/settings",
           {"weeklyOffs": [off], "leaveYearStartMonth": 4})
    t, office = a.nobody, a.office
    path = lambda klass: f"/api/v1/attendance/classes/{klass}"
    roll = lambda klass, day=None: f"{path(klass)}/students" + (f"?date={day}" if day else "")
    body = lambda present, absent, day=TODAY: {"date": str(day), "presentStudentIds": present, "absentStudentIds": absent}
    saved = lambda klass, day=TODAY: (
        json.loads(sql(f"SELECT student_ids FROM class_attendance WHERE class_id = {klass} AND attendance_date = '{day}'") or "null"),
        [int(x) for x in sql(f"SELECT student_id FROM student_absences WHERE class_id = {klass} AND attendance_date = '{day}' ORDER BY student_id").split()])
    everything = lambda: sql("SELECT CONCAT((SELECT COUNT(*) FROM class_attendance), '/', (SELECT COUNT(*) FROM student_absences))")
    marks = lambda answer: {x["studentId"]: x["status"] for x in answer["students"]}
    put, get = "PUT /api/v1/attendance/classes/{id}", "GET /api/v1/attendance/classes/{id}/students"

    me = go(t, "positive", "my profile of a class teacher without a role", 200, "GET", "/api/v1/users/me")
    record("GET /api/v1/users/me", "consistency", "class teacher with the class", (True, True, [{
        "classId": mine, "className": "Roll call", "sectionName": "A", "academicYearId": a.year, "yearName": "2026-2027"}]),
        (me["classTeacher"], me["attendanceEnabled"], me["classTeacherOf"]))
    me = go(a.head, "positive", "my profile of somebody else", 200, "GET", "/api/v1/users/me")
    record("GET /api/v1/users/me", "consistency", "not a class teacher", (False, []), (me["classTeacher"], me["classTeacherOf"]))
    me = go(root, "positive", "my profile of the IT admin", 200, "GET", "/api/v1/users/me")
    record("GET /api/v1/users/me", "consistency", "the IT admin is no class teacher", (False, False), (me["classTeacher"], me["attendanceEnabled"]))

    sheet = go(t, "positive", "the students of my class", 200, "GET", roll(mine))
    record(get, "consistency", "the class once, students by roll number, nobody marked", (mine, ids, ["1", "2", "9", "10"], False, {None}),
           (sheet["classDetails"]["classId"], [x["studentId"] for x in sheet["students"]], [x["rollNumber"] for x in sheet["students"]],
            sheet["attendanceSubmitted"], set(marks(sheet).values())))

    before = everything()
    for who, client in (("the head with every module", a.head), ("another class teacher", office), ("a teacher", a.teacher),
                        ("the IT admin", root), ("class teacher of another school", b.nobody)):
        go(client, "security", who, 403, "GET", roll(mine))
        go(client, "security", who, 403, "PUT", path(mine), body(ids, []))
    for name, klass in (("a colleague's class", other), ("a class of another school", foreign), ("a class that does not exist", 99999999)):
        go(t, "security", name, 403, "GET", roll(klass))
        go(t, "security", name, 403, "PUT", path(klass), body(ids, []))
    go(Client(), "security", "without a login", 401, "GET", roll(mine))
    go(Client(), "security", "without a login", 401, "PUT", path(mine), body(ids, []))
    go(t, "security", "a student of another class", 400, "PUT", path(mine), body(ids, rest[:1]))
    go(t, "security", "a student of another school", 400, "PUT", path(mine), body(ids + strangers, []))
    go(t, "negative", "somebody was not marked", 409, "PUT", path(mine), body(ids[1:], []))
    go(t, "negative", "present and absent", 400, "PUT", path(mine), body(ids, ids[:1]))
    go(t, "negative", "nobody", 409, "PUT", path(mine), body([], []))
    go(t, "negative", "no absent list", 400, "PUT", path(mine), {"date": str(TODAY), "presentStudentIds": ids})
    go(t, "negative", "no date", 400, "PUT", path(mine), {"presentStudentIds": ids, "absentStudentIds": []})
    for bad in ("x", None, -1, 1.5):
        go(t, "negative", "a wrong student ID", 400, "PUT", path(mine), body(ids, [bad]))
    go(t, "boundary", "more than 1000 IDs", 400, "PUT", path(mine), body(list(range(1, 1002)), []))
    go(t, "boundary", "tomorrow", 400, "PUT", path(mine), body(ids, [], TODAY + timedelta(days=1)))
    go(t, "boundary", "tomorrow", 400, "GET", roll(mine, TODAY + timedelta(days=1)))
    go(t, "boundary", "before the year", 400, "PUT", path(mine), body(ids, [], f"{TODAY.year}-03-31"))
    go(t, "boundary", "before the year", 400, "GET", roll(mine, f"{TODAY.year}-03-31"))
    go(t, "negative", "not a date", 400, "GET", roll(mine, "yesterday"))
    go(t, "negative", "class 0", 400, "GET", roll(0))
    off = TODAY - timedelta(days=(TODAY.weekday() - (0 if TODAY.weekday() == 6 else 6)) % 7 or 7)
    go(t, "negative", "a weekly off", 409, "PUT", path(mine), body(ids, [], off))
    record(get, "consistency", "the weekly off has a name", "Weekly off", go(t, "positive", "a weekly off can be opened", 200, "GET", roll(mine, off))["dayOff"])
    record(put, "security", "nothing was saved by all refused calls", before, everything())

    answer = go(t, "positive", "submit", 200, "PUT", path(mine), body(ids[1:], ids[:1]))
    record(put, "consistency", "counts", (3, 1), (answer["presentCount"], answer["absentCount"]))
    record(put, "consistency", "one row for the day, one for the absent student", (ids_sorted := sorted(ids), ids[:1]), saved(mine))
    answer = go(t, "positive", "open it again", 200, "GET", roll(mine))
    record(get, "consistency", "who is absent", (True, {x: "ABSENT" if x == ids[0] else "PRESENT" for x in ids}), (answer["attendanceSubmitted"], marks(answer)))
    go(t, "positive", "the same again", 200, "PUT", path(mine), body(ids[1:], ids[:1]))
    record(put, "consistency", "no duplicates", (ids_sorted, ids[:1]), saved(mine))
    go(t, "positive", "a correction", 200, "PUT", path(mine), body(ids[:2], ids[2:]))
    record(put, "consistency", "corrected", (ids_sorted, sorted(ids[2:])), saved(mine))
    go(t, "positive", "everybody present", 200, "PUT", path(mine), body(ids, []))
    record(put, "consistency", "no absences left", (ids_sorted, []), saved(mine))

    # Joining late and changing class
    past = TODAY - timedelta(days=1 if (TODAY - timedelta(days=1)) != off else 2)
    go(t, "positive", "an earlier day", 200, "PUT", path(mine), body(ids[1:], ids[:1], past))
    late = new_student(a, "RC-LATE", mine, "11")
    record(get, "consistency", "a new student is not marked yet today", None, marks(go(t, "positive", "after a new student", 200, "GET", roll(mine)))[late])
    record(get, "consistency", "and is not in an earlier day that was taken", False, late in marks(go(t, "positive", "the earlier day", 200, "GET", roll(mine, past))))
    go(t, "security", "so nobody can mark them there", 400, "PUT", path(mine), body(ids + [late], [], past))
    go(t, "negative", "today they must be marked", 409, "PUT", path(mine), body(ids, []))
    go(t, "positive", "today with the new student", 200, "PUT", path(mine), body(ids, [late]))
    mover = ids[0]
    go(a.head, "positive", "a student changes class", 200, "PUT", f"{a.students_path}/{mover}", a.student(
        "RC-1", firstName="Roll", academicMapping={"academicYearId": a.year, "classId": other, "rollNumber": "7"}))
    record(get, "consistency", "marked in the old class today, so not again in the new one", sorted(rest),
           sorted(marks(go(office, "positive", "the new class", 200, "GET", roll(other)))))
    record(get, "consistency", "nor on the earlier day", sorted(rest), sorted(marks(go(office, "positive", "the new class", 200, "GET", roll(other, past)))))
    go(office, "security", "the new class cannot mark them for that day", 400, "PUT", path(other), body(rest, [mover], past))
    go(office, "positive", "the new class without them", 200, "PUT", path(other), body(rest, [], past))
    record(get, "consistency", "the old class keeps them for the earlier day", "ABSENT",
           marks(go(t, "positive", "the earlier day", 200, "GET", roll(mine, past)))[mover])
    go(t, "positive", "and can correct it", 200, "PUT", path(mine), body(ids, [], past))
    record(put, "consistency", "corrected", (ids_sorted, []), saved(mine, past))
    go(a.head, "positive", "a student leaves", 200, "PATCH", f"{a.students_path}/{late}/status", {"status": "INACTIVE"})
    sql(f"DELETE FROM student_absences WHERE class_id = {mine} AND attendance_date = '{TODAY}'")
    sql(f"DELETE FROM class_attendance WHERE class_id = {mine} AND attendance_date = '{TODAY}'")
    record(get, "consistency", "without the student who left or moved", sorted(ids[1:]), sorted(marks(go(t, "positive", "a fresh day", 200, "GET", roll(mine)))))
    record(get, "consistency", "the new class has the one who moved", sorted(rest + [mover]), sorted(marks(go(office, "positive", "a fresh day", 200, "GET", roll(other)))))

    # The same moment
    now = ids[1:]
    answers = parallel([lambda n=n: t.call("PUT", path(mine), body([x for x in now if x != now[n % 3]], [now[n % 3]]))[0] for n in range(12)])
    record(put, "concurrent", "12 submits of one class", {200}, set(answers))
    record(put, "concurrent", "one of them is the result", (sorted(now), 1), (saved(mine)[0], len(saved(mine)[1])))
    answers = parallel([lambda n=n: (t if n % 2 else office).call("PUT", path(mine if n % 2 else other), body(
        *((now[1:], now[:1]) if n % 2 else (rest, [mover]))))[0] for n in range(12)])
    record(put, "concurrent", "two classes together", {200}, set(answers))
    count(t, "GET", "/api/v1/users/me")
    count(t, "GET", roll(mine))
    count(t, "PUT", path(mine), body(now[1:], now[:1]))

    # The right ends at once
    go(a.head, "positive", "another class teacher", 200, "PATCH", f"{a.academics}/classes/{mine}/class-teacher", {"teacherId": a.ids["teacher"]})
    go(t, "security", "the former class teacher", 403, "GET", roll(mine))
    go(t, "security", "the former class teacher", 403, "PUT", path(mine), body(now, []))
    record("GET /api/v1/users/me", "consistency", "no class teacher any more", False, t.call("GET", "/api/v1/users/me")[1]["classTeacher"])
    go(a.teacher, "positive", "the new class teacher", 200, "GET", roll(mine))
    purchased = f"school_id = {a.id} AND module_id = (SELECT id FROM modules WHERE module_key = 'ATTENDANCE')"
    sql(f"UPDATE school_module_mapping SET status = 'INACTIVE' WHERE {purchased}")
    go(a.teacher, "security", "the school has no Attendance module", 403, "GET", roll(mine))
    go(a.teacher, "security", "the school has no Attendance module", 403, "PUT", path(mine), body(now, []))
    record("GET /api/v1/users/me", "consistency", "attendance not enabled", False, a.teacher.call("GET", "/api/v1/users/me")[1]["attendanceEnabled"])
    sql(f"UPDATE school_module_mapping SET status = 'ACTIVE' WHERE {purchased}")
    if TODAY.weekday() == 6:
        for s in (a, b):
            go(s.head, "positive", "weekly off back to Sunday", 200, "PUT", s.hrms + "/settings", {"weeklyOffs": ["SUNDAY"], "leaveYearStartMonth": 4})


# --------------------------------------------------------------- holidays and events together
def calendar(root, a, b):
    """In 2031 and 2032, where no other check has holidays, and from today on for the dashboard."""
    print("\nSchool calendar: the Super Admin's events with HR's holidays")
    path, events, holidays = a.calendar, a.calendar + "/events", a.hrms + "/holidays"
    get, post, put = "GET /api/v1/calendar/school/{id}", "POST " + template(events), "PUT " + template(events) + "/{id}"
    delete, soon = "DELETE " + template(events) + "/{id}", get + "/upcoming"
    show = lambda items: [(x["type"], x["heading"], x["startDate"], x["endDate"]) for x in items]
    period = lambda first, last: f"{path}?from={first}&to={last}"
    december = period("2031-12-01", "2031-12-31")

    go(a.office, "positive", "HR adds 10 days of Christmas", 201, "POST", holidays,
       {"holidayName": "Christmas", "startDate": "2031-12-25", "endDate": "2032-01-03"})
    go(a.office, "positive", "a single holiday", 201, "POST", holidays, {"holidayName": "Founders day", "startDate": "2031-12-05"})
    go(a.office, "positive", "the same name again later", 201, "POST", holidays, {"holidayName": "Founders day", "startDate": "2031-12-08"})
    gathering = {"heading": "  Annual   gathering ", "description": "  In the main hall  ", "startDate": "2031-12-20", "endDate": "2031-12-21"}
    first = go(a.head, "positive", "Super Admin creates an event", 201, "POST", events, gathering)["id"]
    second = go(root, "positive", "the IT admin too, without a description and end date", 201, "POST", events,
                {"heading": "Sports day", "startDate": "2031-12-25"})["id"]
    expected = [("HOLIDAY", "Founders day", "2031-12-05", "2031-12-05"), ("HOLIDAY", "Founders day", "2031-12-08", "2031-12-08"),
                ("EVENT", "Annual gathering", "2031-12-20", "2031-12-21"), ("HOLIDAY", "Christmas", "2031-12-25", "2032-01-03"),
                ("EVENT", "Sports day", "2031-12-25", "2031-12-25")]
    for who, client in (("Super Admin", a.head), ("staff without a role", a.nobody), ("teacher", a.teacher), ("HR", a.office), ("IT admin", root)):
        items = go(client, "positive", who, 200, "GET", december)
        record(get, "consistency", f"{who}: both, by date, Christmas once with its real end", expected, show(items))
    record(get, "consistency", "event ID and description only where they belong",
           [(None, None), (None, None), (first, "In the main hall"), (None, None), (second, None)], [(x["eventId"], x["description"]) for x in items])
    record(get, "consistency", "a period inside a holiday keeps its real start", [expected[3]], show(go(a.nobody, "positive", "January", 200, "GET", period("2032-01-01", "2032-01-31"))))
    record(get, "boundary", "the last day of an event", [expected[2]], show(go(a.nobody, "positive", "one day", 200, "GET", period("2031-12-21", "2031-12-21"))))
    record(get, "boundary", "the day after it", [], show(go(a.nobody, "positive", "one day", 200, "GET", period("2031-12-22", "2031-12-24"))))
    record(get, "consistency", "only from: to the end of that month", expected[2:], show(go(a.nobody, "positive", "only from", 200, "GET", f"{path}?from=2031-12-20")))
    record(get, "consistency", "only to: from the start of that month", expected[:2], show(go(a.nobody, "positive", "only to", 200, "GET", f"{path}?to=2031-12-10")))
    long = go(a.head, "boundary", "an event of 101 days", 201, "POST", events, {"heading": "Exhibition", "startDate": "2032-02-01", "endDate": "2032-05-11"})["id"]
    record(get, "boundary", "found on its last day", [("EVENT", "Exhibition", "2032-02-01", "2032-05-11")],
           show(go(a.nobody, "positive", "its last day", 200, "GET", period("2032-05-11", "2032-05-11"))))
    record(get, "security", "nothing of it in the other school", [], go(b.nobody, "positive", "the other school", 200, "GET", december.replace(path, b.calendar)))
    go(a.nobody, "boundary", "one year", 200, "GET", period("2031-01-01", "2032-01-02"))
    go(a.nobody, "boundary", "more than a year", 400, "GET", period("2031-01-01", "2032-01-03"))
    go(a.nobody, "negative", "the wrong way round", 400, "GET", period("2031-12-31", "2031-12-01"))
    go(a.nobody, "negative", "not a date", 400, "GET", f"{path}?from=x")
    go(a.nobody, "boundary", "the last month there is", 200, "GET", period("9999-12-01", "9999-12-31"))
    go(a.nobody, "boundary", "the first month there is", 200, "GET", f"{path}?from=1900-01-01")
    go(root, "negative", "a school that does not exist", 404, "GET", "/api/v1/calendar/school/99999999")
    go(root, "negative", "an event for it", 404, "POST", "/api/v1/calendar/school/99999999/events", gathering)

    for field, value in (("heading", None), ("heading", "  "), ("heading", "x" * 151), ("description", "x" * 501), ("startDate", None),
                         ("startDate", "x"), ("startDate", "0026-12-20"), ("endDate", "2031-12-19"), ("endDate", "2032-03-30")):
        for method, url in (("POST", events), ("PUT", f"{events}/{first}")):
            go(a.head, "negative", f"wrong {field}", 400, method, url, {**gathering, field: value})
    go(a.head, "negative", "the same event twice", 409, "POST", events, {**gathering, "heading": "annual gathering"})
    go(a.head, "negative", "changed into the same event", 409, "PUT", f"{events}/{second}", gathering)
    answers = [x for x, _ in parallel([lambda: a.head.call("POST", events, {"heading": "Double click", "startDate": "2033-01-05"})] * 8)]
    record(post, "concurrent", "the same event 8 times: exactly one is saved, no 5xx", (1, 7), (answers.count(201), answers.count(409)))
    go(a.head, "positive", "text with special characters", 201, "POST", events, {"heading": "वार्षिक स्नेहसंमेलन <b>'\";--", "description": "x" * 500, "startDate": "2033-02-05"})
    record(get, "consistency", "comes back unchanged", "वार्षिक स्नेहसंमेलन <b>'\";--", a.nobody.call("GET", period("2033-02-01", "2033-02-28"))[1][0]["heading"])

    go(a.head, "positive", "update", 200, "PUT", f"{events}/{first}", {"heading": "Annual day", "startDate": "2031-12-22"})
    record(put, "consistency", "changed, without the old description and end date", [(first, "Annual day", None, "2031-12-22", "2031-12-22")],
           [(x["eventId"], x["heading"], x["description"], x["startDate"], x["endDate"]) for x in a.nobody.call("GET", period("2031-12-20", "2031-12-22"))[1]])
    go(a.head, "negative", "an event that does not exist", 404, "PUT", f"{events}/99999999", gathering)
    go(a.head, "negative", "an event that does not exist", 404, "DELETE", f"{events}/99999999")
    count(a.nobody, "GET", december)
    count(a.nobody, "GET", path + "/upcoming")
    count(a.head, "POST", events, {"heading": "Counted", "startDate": "2033-03-05"})
    count(a.head, "PUT", f"{events}/{first}", {"heading": "Annual day", "startDate": "2031-12-22"})
    if LOG:
        count(a.head, "DELETE", f"{events}/{first}")
    else:
        go(a.head, "positive", "delete", 204, "DELETE", f"{events}/{first}")
    record(delete, "consistency", "gone", 404, a.head.call("DELETE", f"{events}/{first}")[0])
    record(delete, "consistency", "the others stay", expected[3:], show(a.nobody.call("GET", period("2031-12-20", "2031-12-31"))[1]))

    # The dashboard
    day = lambda n: str(TODAY + timedelta(days=n))
    for heading, start, end in (("Ended yesterday", -3, -1), ("Running", -2, 1), ("Today", 0, 0), ("Tomorrow", 1, 1)):
        go(a.head, "positive", "an event near today", 201, "POST", events, {"heading": heading, "startDate": day(start), "endDate": day(end)})
    items = show(go(a.nobody, "positive", "upcoming", 200, "GET", path + "/upcoming?limit=50"))
    record(soon, "consistency", "running, today and later, not what has ended", ["Running", "Today", "Tomorrow"], [x[1] for x in items][:3])
    record(soon, "consistency", "sorted by date, holidays and events", (sorted(x[2] for x in items), {"HOLIDAY", "EVENT"}), ([x[2] for x in items], {x[0] for x in items}))
    record(soon, "consistency", "nothing later than one year", True, max(x[2] for x in items) <= str(TODAY + timedelta(days=366)))
    record(soon, "boundary", "limit 2", items[:2], show(go(a.nobody, "boundary", "limit 2", 200, "GET", path + "/upcoming?limit=2")))
    record(soon, "consistency", "10 without a limit", items[:10], show(a.nobody.call("GET", path + "/upcoming")[1]))
    for bad in ("0", "51", "x"):
        go(a.nobody, "boundary", "wrong limit", 400, "GET", path + "/upcoming?limit=" + bad)
    this_month = show(go(a.nobody, "positive", "without dates", 200, "GET", path))
    record(get, "consistency", "without dates it is this month", True, ("EVENT", "Today", day(0), day(0)) in this_month
           and all(x[2][:7] <= day(0)[:7] <= x[3][:7] for x in this_month))

    # A default feature: no module, neither for the school nor for the role
    sql(f"UPDATE school_module_mapping SET status = 'INACTIVE' WHERE school_id = {a.id}")
    go(a.nobody, "positive", "the school has purchased nothing", 200, "GET", december)
    go(a.nobody, "positive", "the school has purchased nothing", 200, "GET", path + "/upcoming")
    extra = go(a.head, "positive", "the Super Admin without any module", 201, "POST", events, {"heading": "No module", "startDate": "2033-04-05"})["id"]
    go(a.head, "positive", "the Super Admin without any module", 204, "DELETE", f"{events}/{extra}")
    go(a.office, "security", "HR without the module", 403, "POST", holidays, {"holidayName": "X", "startDate": "2033-05-05"})
    sql(f"UPDATE school_module_mapping SET status = 'ACTIVE' WHERE school_id = {a.id}")
    held = f"user_id = {a.ids['head']} AND role_id = {a.roles['Super Admin']}"
    sql(f"UPDATE user_role_mapping SET status = 'INACTIVE' WHERE {held}")
    go(a.head, "security", "the role was taken away: at once no events", 403, "POST", events, gathering)
    go(a.head, "security", "the role was taken away: at once no events", 403, "DELETE", f"{events}/{second}")
    sql(f"UPDATE user_role_mapping SET status = 'ACTIVE' WHERE {held}")


def timetable(root, a, b):
    """In classes and subjects of its own, so that the other checks cannot disturb it."""
    print("\nTimetable: the Super Admin sets the school day, the class teachers fill it")
    base, h = a.timetable, a.head
    timings, t_get, t_put = base + "/timings", "GET " + template(base + "/timings"), "PUT " + template(base + "/timings")
    rooms = {"A": "Room 301", "B": "Room 302", "C": None}
    teachers = {"A": "nobody", "B": "office", "C": "teacher"}
    def class_id(section, name="Week"):
        return int(sql(f"SELECT id FROM school_classes WHERE school_id = {a.id} AND class_name = '{name}' AND section_name = '{section}'"))
    for x, room in rooms.items():
        go(h, "positive", "a class", 201, "POST", a.academics + "/classes", a.class_body(x, className="Week", room=room, classTeacherId=a.ids[teachers[x]]))
    ids = {x: class_id(x) for x in rooms}
    def subject(code, x, teacher):
        go(h, "positive", "a subject", 201, "POST", a.academics + "/subjects", {
            "classIds": [ids[x]], "subjectName": code, "subjectCode": code, "teacherId": teacher and a.ids[teacher]})
        return int(sql(f"SELECT id FROM subjects WHERE class_id = {ids[x]} AND subject_code = '{code}'"))
    # Science of A and Physics of B have the same teacher
    science, english = subject("Science", "A", "victim"), subject("English", "A", "office")
    physics, art, music = subject("Physics", "B", "victim"), subject("Art", "B", "head"), subject("Music", "B", None)
    c_sub = subject("Drawing", "C", "nobody")
    week = {x: f"{base}/classes/{i}" for x, i in ids.items()}
    api = {m: f"{m} {template(week['A'])}/slots" + ("" if m == "POST" else "/{id}") for m in ("POST", "PUT", "DELETE")}
    def lesson(sub, day="MONDAY", period="Period 1", **more):
        return a.lesson(day, period, subjectId=sub, **more)
    def add(client, name, status, x, *lessons):
        return go(client, "positive" if status == 201 else "negative", name, status, "POST", week[x] + "/slots", {"slots": list(lessons)})
    def view(x, client=None):
        return go(client or a.nobody, "positive", "the week of a class", 200, "GET", week[x])
    def show(x):
        names = {v: k for k, v in a.periods.items()}
        return [(s["day"], names.get(s["periodId"]), s["subjectName"], s["room"]) for s in view(x)["slots"]]

    # The school day
    day = go(a.nobody, "positive", "everybody of the school", 200, "GET", timings)
    record(t_get, "consistency", "start, end and number of periods", ("08:00", "14:00", 6, 9),
           (day["startTime"], day["endTime"], day["numberOfPeriods"], len(day["periods"])))
    record(t_get, "consistency", "lunch break", ("BREAK", "11:15", "12:00"), next((p["type"], p["startTime"], p["endTime"]) for p in day["periods"] if p["name"] == "Lunch break"))
    go(h, "negative", "set twice", 409, "POST", timings, a.timings())
    go(root, "negative", "a year that does not exist", 404, "GET", timings + "?yearId=99999999")
    go(h, "negative", "not set for the old year", 404, "GET", f"{timings}?yearId={a.old_year}")
    go(h, "negative", "an archived year", 409, "POST", f"{timings}?yearId={a.old_year}", a.timings())
    go(h, "security", "the year of another school", 404, "PUT", f"{timings}?yearId={b.year}", a.timings())
    ok = ("PERIOD", "Period 1", "08:00", "09:00")
    for name, bad in {
            "end before start": a.timings(startTime="15:00"), "no periods": {**a.timings(), "periods": []},
            "only a break": a.timings([("BREAK", "X", "08:00", "09:00")]), "overlap": a.timings([ok, ("PERIOD", "Period 2", "08:59", "09:30")]),
            "the same time": a.timings([ok, ("PERIOD", "Period 2", "08:00", "09:00")]), "before the school starts": a.timings([("PERIOD", "Early", "07:59", "09:00")]),
            "after the school ends": a.timings([("PERIOD", "Late", "13:00", "14:01")]), "period ends before it starts": a.timings([("PERIOD", "X", "10:00", "09:00")]),
            "period without length": a.timings([("PERIOD", "X", "10:00", "10:00")]), "name twice": a.timings([ok, ("BREAK", " period  1", "09:00", "10:00")]),
            "no name": a.timings([("PERIOD", " ", "08:00", "09:00")]), "long name": a.timings([("PERIOD", "x" * 51, "08:00", "09:00")]),
            "wrong type": a.timings([("LUNCH", "X", "08:00", "09:00")]), "wrong time": a.timings([("PERIOD", "X", "8", "09:00")]),
            "no start": a.timings(startTime=None), "null period": {**a.timings(), "periods": [None]},
            "31 periods": a.timings([("PERIOD", f"P{i}", f"08:{i:02}", f"08:{i + 1:02}") for i in range(31)]),
            "a period of another school": a.timings([(*ok, b.periods["Period 1"])]), "an ID twice": a.timings([(*ok, a.periods["Period 1"]), ("PERIOD", "Period 2", "09:00", "10:00", a.periods["Period 1"])])}.items():
        go(h, "negative", name, 400, "PUT", timings, bad)
    record(t_put, "consistency", "nothing changed by the wrong ones", day, a.nobody.call("GET", timings)[1])

    # Who may fill the timetable
    me = go(a.nobody, "positive", "profile", 200, "GET", "/api/v1/users/me")
    record("GET /api/v1/users/me", "consistency", "timetable enabled", True, me["timetableEnabled"])
    add(a.nobody, "the class teacher, a whole week at once", 201, "A", *[lesson(science, d) for d in ("MONDAY", "WEDNESDAY", "SATURDAY")],
        lesson(english, "MONDAY", "Period 2"), lesson(english, "FRIDAY", "Period 6", room="  Language   lab "), lesson(english, "TUESDAY", "Period 3", room="room 301"))
    expected = [("MONDAY", "Period 1", "Science", "Room 301"), ("MONDAY", "Period 2", "English", "Room 301"), ("TUESDAY", "Period 3", "English", "Room 301"),
                ("WEDNESDAY", "Period 1", "Science", "Room 301"), ("FRIDAY", "Period 6", "English", "Language lab"), ("SATURDAY", "Period 1", "Science", "Room 301")]
    record("GET " + template(week["A"]), "consistency", "sorted, with the room of the class or the lab", expected, show("A"))
    answer = view("A")
    record("GET " + template(week["A"]), "consistency", "subjects for the form", [("English", a.ids["office"]), ("Science", a.ids["victim"])],
           [(s["subjectName"], s["teacher"]["id"]) for s in answer["subjects"]])
    record("GET " + template(week["A"]), "consistency", "class teacher and periods", (a.ids["nobody"], day["periods"]), (answer["classTeacher"]["id"], answer["periods"]))
    record("GET " + template(week["A"]), "consistency", "canEdit", (True, False, True, True), tuple(view("A", c)["canEdit"] for c in (a.nobody, a.office, h, root)))
    add(a.office, "the class teacher of another class", 403, "A", lesson(science, "THURSDAY"))
    add(a.teacher, "a teacher who is not the class teacher", 403, "A", lesson(science, "THURSDAY"))
    add(h, "the Super Admin", 201, "B", lesson(art, "MONDAY"))
    add(root, "the IT admin", 201, "B", lesson(art, "TUESDAY"))
    go(a.nobody, "negative", "a class that does not exist", 404, "GET", f"{base}/classes/99999999")
    go(h, "negative", "a class that does not exist", 404, "POST", f"{base}/classes/99999999/slots", {"slots": [lesson(science)]})

    # Clashes
    before = show("A"), show("B")
    clash = add(a.office, "the teacher is busy", 409, "B", lesson(physics, "WEDNESDAY"))
    record(api["POST"], "consistency", "says where", "The timetable has a clash. Wednesday, Period 1: Victim Test already teaches Week A.", clash["message"].replace(a.head.call("GET", f"/api/v1/users/{a.ids['victim']}")[1].get("lastName") or "Test", "Test"))
    clash = add(a.office, "the room is busy", 409, "B", lesson(art, "FRIDAY", "Period 6", room="LANGUAGE LAB"))
    record(api["POST"], "consistency", "says where", "The timetable has a clash. Friday, Period 6: Language lab is already used by Week A.", clash["message"])
    add(a.office, "the class room of another class is busy", 409, "B", lesson(art, "WEDNESDAY", "Period 1", room="Room 301"))
    add(a.office, "the class is busy", 409, "B", lesson(physics, "MONDAY"))
    add(a.office, "two lessons at the same time in one request", 409, "B", lesson(art, "THURSDAY"), lesson(physics, "THURSDAY"))
    add(a.office, "one of two clashes: nothing is saved", 409, "B", lesson(art, "THURSDAY"), lesson(physics, "SATURDAY"))
    add(a.office, "a subject without a teacher", 409, "B", lesson(music, "THURSDAY"))
    add(a.office, "a break", 400, "B", lesson(art, "THURSDAY", "Lunch break"))
    add(a.office, "a subject of another class", 400, "B", lesson(science, "THURSDAY"))
    add(a.office, "a period of another school", 400, "B", {**lesson(art, "THURSDAY"), "periodId": b.periods["Period 1"]})
    for field, value in (("day", None), ("day", "FUNDAY"), ("subjectId", None), ("subjectId", 0), ("periodId", None), ("room", "x" * 51)):
        add(a.office, f"wrong {field}", 400, "B", {**lesson(art, "THURSDAY"), field: value})
    go(a.office, "negative", "no lessons", 400, "POST", week["B"] + "/slots", {"slots": []})
    go(a.office, "negative", "null lesson", 400, "POST", week["B"] + "/slots", {"slots": [None]})
    record(api["POST"], "consistency", "the refused ones changed nothing", before, (show("A"), show("B")))
    add(a.teacher, "a class without a room never has a room clash", 201, "C", lesson(c_sub, "MONDAY"), lesson(c_sub, "TUESDAY"))

    # The week of a teacher
    of = lambda who, client=a.nobody, more="": go(client, "positive", "the week of a teacher", 200, "GET", f"{base}/teachers/{a.ids[who]}{more}")
    t_api = "GET " + template(base) + "/teachers/{id}"
    record(t_api, "consistency", "lessons with class and room", [("MONDAY", "Science", "Week", "A", "Room 301"), ("WEDNESDAY", "Science", "Week", "A", "Room 301"), ("SATURDAY", "Science", "Week", "A", "Room 301")],
           [(s["day"], s["subjectName"], s["className"], s["sectionName"], s["room"]) for s in of("victim")["slots"]])
    record(t_api, "consistency", "nothing in the old year", [], of("victim", more=f"?yearId={a.old_year}")["slots"])
    go(a.nobody, "security", "a teacher of another school", 404, "GET", f"{base}/teachers/{b.ids['teacher']}")
    go(a.nobody, "negative", "a wrong year", 404, "GET", f"{base}/teachers/{a.ids['teacher']}?yearId={b.year}")

    # Change and remove one lesson
    slots = {(s["day"], s["subjectName"]): s["id"] for s in view("B")["slots"]}
    one = f"{week['B']}/slots/{slots['TUESDAY', 'Art']}"
    go(a.office, "positive", "the same again", 200, "PUT", one, lesson(art, "TUESDAY"))
    go(a.office, "positive", "another subject, day, period and room", 200, "PUT", one, lesson(physics, "THURSDAY", "Period 4", room="Physics lab"))
    record(api["PUT"], "consistency", "changed", [("MONDAY", "Period 1", "Art", "Room 302"), ("THURSDAY", "Period 4", "Physics", "Physics lab")], show("B"))
    go(a.office, "negative", "onto a lesson of the class", 409, "PUT", one, lesson(physics, "MONDAY"))
    go(a.office, "negative", "onto a busy teacher", 409, "PUT", one, lesson(physics, "WEDNESDAY"))
    go(a.nobody, "security", "not the class teacher", 403, "PUT", one, lesson(physics, "FRIDAY"))
    go(a.nobody, "security", "not the class teacher", 403, "DELETE", one)
    go(a.nobody, "security", "a lesson of another class in the own class", 404, "DELETE", one.replace(week["B"], week["A"]))
    go(a.nobody, "security", "a lesson of another class in the own class", 404, "PUT", one.replace(week["B"], week["A"]), lesson(science, "FRIDAY"))
    count(a.nobody, "GET", timings)
    count(a.nobody, "GET", week["A"])
    count(a.nobody, "GET", f"{base}/teachers/{a.ids['victim']}")
    count(a.office, "PUT", one, lesson(physics, "THURSDAY", "Period 4", room="Physics lab"))
    count(a.office, "POST", week["B"] + "/slots", {"slots": [lesson(art, "FRIDAY", f"Period {i}") for i in range(1, 6)]})
    go(a.office, "positive", "remove", 204, "DELETE", one)
    go(a.office, "negative", "remove twice", 404, "DELETE", one)
    sql(f"DELETE FROM timetable_slots WHERE class_id = {ids['B']} AND day_of_week = 'FRIDAY'")

    # Changes in Academic Management must fit the timetable too
    subjects, classes = a.academics + "/subjects", a.academics + "/classes"
    body = lambda name, teacher, **more: {"subjectName": name, "subjectCode": name, "teacherId": teacher and a.ids[teacher], "status": "ACTIVE", **more}
    for method, path, data in (("PATCH", f"{subjects}/{art}/teacher", {"teacherId": a.ids["victim"]}), ("PUT", f"{subjects}/{art}", body("Art", "victim"))):
        go(h, "negative", "the new subject teacher is busy on Monday", 409, method, path, data)
    record("PATCH " + template(subjects) + "/{id}/teacher", "consistency", "the teacher stays", str(a.ids["head"]), sql(f"SELECT teacher_id FROM subjects WHERE id = {art}"))
    go(h, "positive", "a teacher who is free", 200, "PATCH", f"{subjects}/{art}/teacher", {"teacherId": a.ids["office"]})
    record(t_api, "consistency", "the timetable follows the subject", [("MONDAY", "Art")], [(s["day"], s["subjectName"]) for s in of("office")["slots"] if s["subjectName"] == "Art"])
    room = lambda x, value, **more: {**a.class_body(x, className="Week", classTeacherId=a.ids[teachers[x]]), "room": value, "status": "ACTIVE", **more}
    go(h, "negative", "B moves to the room of A, both have lessons on Monday", 409, "PUT", f"{classes}/{ids['B']}", room("B", "Room 301"))
    go(h, "positive", "a free room", 200, "PUT", f"{classes}/{ids['A']}", room("A", "Room 303"))
    record("PUT " + template(classes) + "/{id}", "consistency", "lessons move with the class, not the lab", {"Room 303", "Language lab"}, {s[3] for s in show("A")})
    go(h, "positive", "the class becomes inactive", 200, "PUT", f"{classes}/{ids['A']}", room("A", "Room 303", status="INACTIVE"))
    go(a.nobody, "negative", "no timetable of an inactive class", 404, "GET", week["A"])
    add(a.office, "its teacher is free now", 201, "B", lesson(physics, "WEDNESDAY"))
    go(h, "negative", "active again, but the teacher is busy now", 409, "PUT", f"{classes}/{ids['A']}", room("A", "Room 303"))
    go(h, "positive", "the subject becomes inactive", 200, "PUT", f"{subjects}/{physics}", body("Physics", "victim", status="INACTIVE"))
    record("PUT " + template(subjects) + "/{id}", "consistency", "and leaves the timetable", [("MONDAY", "Period 1", "Art", "Room 302")], show("B"))
    go(h, "positive", "active again", 200, "PUT", f"{classes}/{ids['A']}", room("A", "Room 303"))
    record("PUT " + template(classes) + "/{id}", "consistency", "with its timetable", len(expected), len(show("A")))
    go(h, "positive", "the subject without a teacher", 200, "PUT", f"{subjects}/{science}", body("Science", None))
    record("GET " + template(week["A"]), "consistency", "the lesson stays, without a teacher", None, view("A")["slots"][0]["teacher"])
    go(h, "positive", "with the teacher again", 200, "PUT", f"{subjects}/{science}", body("Science", "victim"))

    # The Super Admin changes the school day
    saved = [[p["type"], p["name"], p["startTime"], p["endTime"], p["id"]] for p in a.nobody.call("GET", timings)[1]["periods"]]
    later = [list(p) for p in saved]
    later[0][1:3] = ["Prayer and period 1", "07:45"]
    go(h, "positive", "another name and time", 200, "PUT", timings, a.timings(later, startTime="07:45"))
    changed = a.nobody.call("GET", week["A"])[1]
    record(t_put, "consistency", "the lessons stay in the period", (len(expected), "07:45", "Prayer and period 1"), (len(changed["slots"]), changed["periods"][0]["startTime"], changed["periods"][0]["name"]))
    short = [p for p in saved if p[1] != "Period 6"]
    refused = go(h, "negative", "a period with lessons is left out", 409, "PUT", timings, a.timings(short))
    record(t_put, "consistency", "says how many", "The timetables of the classes have 1 lesson in Period 6. Please confirm that they are removed.", refused["message"])
    pause = [[*p] if p[1] != "Period 6" else ["BREAK", *p[1:]] for p in saved]
    go(h, "negative", "a period with lessons becomes a break", 409, "PUT", timings, a.timings(pause))
    record(t_put, "consistency", "nothing removed yet", len(expected), len(show("A")))
    go(h, "positive", "confirmed", 200, "PUT", timings + "?removeLessons=true", a.timings(short))
    record(t_put, "consistency", "only that lesson is gone", [x for x in expected if x[1] != "Period 6"], [(d, p, s, "Room 301") for d, p, s, _ in show("A")])
    go(h, "positive", "a new period", 200, "PUT", timings, a.timings([*short, ("PERIOD", "Period 6", "13:00", "14:00")]))
    a.periods = {p["name"]: p["id"] for p in a.nobody.call("GET", timings)[1]["periods"]}
    record(t_put, "consistency", "nine again, the others with the same ID", (9, saved[0][4]), (len(a.periods), a.periods["Period 1"]))
    count(h, "PUT", timings, a.timings([(p["type"], p["name"], p["startTime"], p["endTime"], p["id"]) for p in a.nobody.call("GET", timings)[1]["periods"]]))

    # The same moment: each of these pairs would clash
    victim, wins = a.ids["victim"], []
    go(h, "positive", "physics again", 200, "PUT", f"{subjects}/{physics}", body("Physics", "victim"))
    for i in range(12):
        period, d = f"Period {2 + i % 4}", ("THURSDAY", "FRIDAY", "SATURDAY")[i // 4]
        answers = parallel([lambda: a.nobody.call("POST", week["A"] + "/slots", {"slots": [lesson(science, d, period)]}),
                            lambda: a.office.call("POST", week["B"] + "/slots", {"slots": [lesson(physics, d, period)]})])
        wins.append(sorted(s for s, _ in answers))
    record(api["POST"], "concurrent", "one teacher in two classes: exactly one is saved", [[201, 409]] * 12, wins)
    broken, codes = 0, set()
    for i in range(12):
        sql(f"DELETE FROM timetable_slots WHERE class_id IN ({ids['A']}, {ids['B']}); UPDATE subjects SET teacher_id = {a.ids['head']} WHERE id = {art}")
        a.nobody.call("POST", week["A"] + "/slots", {"slots": [lesson(science)]})
        codes |= {s for s, _ in parallel([lambda: a.office.call("POST", week["B"] + "/slots", {"slots": [lesson(art)]}),
                                         lambda: h.call("PATCH", f"{subjects}/{art}/teacher", {"teacherId": victim}),
                                         lambda: h.call("PUT", f"{classes}/{ids['B']}", room("B", "Room 303")),
                                         lambda: h.call("PUT", timings, a.timings([(p["type"], p["name"], p["startTime"], p["endTime"], p["id"]) for p in a.nobody.call("GET", timings)[1]["periods"]]))])}
        broken += sql(f"""SELECT COUNT(*) FROM timetable_slots x JOIN timetable_slots y ON y.period_id = x.period_id AND y.day_of_week = x.day_of_week AND y.id > x.id
            JOIN subjects sx ON sx.id = x.subject_id JOIN subjects sy ON sy.id = y.subject_id JOIN school_classes cx ON cx.id = x.class_id JOIN school_classes cy ON cy.id = y.class_id
            WHERE x.school_id = {a.id} AND (sx.teacher_id = sy.teacher_id OR COALESCE(x.room, cx.room) = COALESCE(y.room, cy.room))""") != "0"
        h.call("PUT", f"{classes}/{ids['B']}", room("B", "Room 302"))
    record("all APIs", "concurrent", "lesson, teacher, room and timings at once: never a clash, no 5xx", (0, True), (broken, max(codes) < 500), codes)
    one_wins = [s for s, _ in parallel([lambda: h.call("POST", week["C"] + "/slots", {"slots": [lesson(c_sub, "FRIDAY")]})] * 8)]
    record(api["POST"], "concurrent", "the same lesson 8 times: exactly one is saved", (1, 7), (one_wins.count(201), one_wins.count(409)))

    # The next year gets the periods, not the lessons
    sql(f"CALL prepare_academic_year({a.id}, '2040-2041', '2040-41', '2040-04-01', '2041-03-31', NULL)")
    nxt = int(sql(f"SELECT id FROM academic_years WHERE school_id = {a.id} AND year_name = '2040-2041'"))
    copied = go(a.nobody, "positive", "the next year", 200, "GET", f"{timings}?yearId={nxt}")
    record("prepare_academic_year", "consistency", "the school day is copied", (("08:00", "14:00"), [p["name"] for p in a.nobody.call("GET", timings)[1]["periods"]]),
           ((copied["startTime"], copied["endTime"]), [p["name"] for p in copied["periods"]]))
    record("prepare_academic_year", "consistency", "lessons are not", "0", sql(f"SELECT COUNT(*) FROM timetable_slots s JOIN school_classes c ON c.id = s.class_id WHERE c.academic_year_id = {nxt}"))
    sql(f"DELETE FROM timetable_periods WHERE academic_year_id = {nxt}")
    new_c = int(sql(f"SELECT id FROM school_classes WHERE academic_year_id = {nxt} AND class_name = 'Week' AND section_name = 'A'"))
    new_s = int(sql(f"SELECT id FROM subjects WHERE class_id = {new_c} AND subject_code = 'Science'"))
    go(h, "negative", "no lessons before the school timings", 409, "POST", f"{base}/classes/{new_c}/slots", {"slots": [lesson(new_s)]})
    record("GET " + template(week["A"]), "consistency", "a timetable without timings is empty", ([], []), (lambda x: (x["periods"], x["slots"]))(go(a.nobody, "positive", "no timings", 200, "GET", f"{base}/classes/{new_c}")))
    statuses = [s for s, _ in parallel([lambda: h.call("POST", f"{timings}?yearId={nxt}", a.timings())] * 6)]
    record("POST " + template(timings), "concurrent", "6 times at once: exactly one is saved", (1, 5), (statuses.count(201), statuses.count(409)))

    # Without the module, and without the role
    sql(f"UPDATE school_module_mapping SET status = 'INACTIVE' WHERE school_id = {a.id} AND module_id = (SELECT id FROM modules WHERE module_key = 'TIMETABLE_MGMT')")
    for method, path, data in (("GET", timings, None), ("PUT", timings, a.timings()), ("GET", week["A"], None), ("POST", week["A"] + "/slots", {"slots": [lesson(science)]})):
        go(h, "security", "the school has not purchased the module", 403, method, path, data)
    record("GET /api/v1/users/me", "consistency", "timetable not enabled", False, a.nobody.call("GET", "/api/v1/users/me")[1]["timetableEnabled"])
    sql(f"UPDATE school_module_mapping SET status = 'ACTIVE' WHERE school_id = {a.id}")
    held = f"user_id = {a.ids['head']} AND role_id = {a.roles['Super Admin']}"
    sql(f"UPDATE user_role_mapping SET status = 'INACTIVE' WHERE {held}")
    go(h, "security", "the Super Admin role was taken away", 403, "PUT", timings, a.timings())
    add(h, "the Super Admin role was taken away", 403, "A", lesson(science, "SUNDAY"))
    sql(f"UPDATE user_role_mapping SET status = 'ACTIVE' WHERE {held}")


# --------------------------------------------------------------- exams, marks and report cards
def exams(root, a, b):
    """In classes, subjects and students of its own, so that the other checks cannot disturb it."""
    print("\nExams: the Super Admin opens an exam, the teachers enter marks, the class teacher locks")
    base, h = a.exams, a.head
    boss, maths_t, other, stranger = a.nobody, a.office, a.teacher, login(a.names["victim"])
    # Class A: class teacher "nobody", Maths by "office", Science by "teacher". Class B: class teacher "office".
    def class_id(section, year=None):
        return int(sql(f"SELECT id FROM school_classes WHERE academic_year_id = {year or a.year} AND class_name = 'Exam' AND section_name = '{section}'"))
    for x, who in (("A", "nobody"), ("B", "office"), ("C", "nobody")):
        go(h, "positive", "a class", 201, "POST", a.academics + "/classes", a.class_body(x, className="Exam", classTeacherId=a.ids[who]))
    ids = {x: class_id(x) for x in "ABC"}
    def subject(code, x, teacher, klass=None):
        go(h, "positive", "a subject", 201, "POST", a.academics + "/subjects", {
            "classIds": [ids[x]], "subjectName": code, "subjectCode": code, "teacherId": teacher and a.ids[teacher]})
        return int(sql(f"SELECT id FROM subjects WHERE class_id = {ids[x]} AND subject_code = '{code}'"))
    maths, science, sports = subject("Maths", "A", "office"), subject("Science", "A", "teacher"), subject("Sports", "A", None)
    b_maths = subject("Maths", "B", "teacher")
    def new_student(n, x, first="Exam"):
        return go(h, "positive", "a student", 201, "POST", a.students_path, a.student(5000 + n, firstName=first, lastName=f"S{n}",
                  academicMapping={"academicYearId": a.year, "classId": ids[x], "rollNumber": str(n)}))["id"]
    pupils = [new_student(n, "A") for n in (1, 2, 10)]
    one, two, ten = pupils
    in_b = [new_student(n, "B") for n in (21, 22)]
    body = {"examName": "  Mid-term   exam ", "description": " Half year ", "startDate": f"{TODAY.year}-10-05", "endDate": f"{TODAY.year}-10-20", "classIds": [ids["A"], ids["B"]]}
    api = lambda path, method="GET": f"{method} {template(path)}"
    message = lambda answer: answer["message"]

    # Grades
    grades = base + "/grades"
    scale = [("A1", 91), ("A2", 81), ("B1", 71), ("B2", 61), ("C", 33), ("E", 0)]
    as_body = lambda items: {"grades": [{"grade": g, "minPercentage": p} for g, p in items]}
    sql(f"DELETE FROM grade_ranges WHERE academic_year_id = {a.year}")
    record(api(grades), "boundary", "none set yet", [], go(boss, "positive", "everybody of the school", 200, "GET", grades)["grades"])
    go(h, "positive", "set the grades, in any order", 200, "PUT", grades, as_body(scale[::-1]))
    record(api(grades), "consistency", "the highest first", as_body(scale)["grades"], go(other, "positive", "a teacher", 200, "GET", grades)["grades"])
    for name, bad in {"no grades": [], "a grade twice": [("A", 50), (" a ", 0)], "a percentage twice": [("A", 0), ("B", 0)], "not from 0": [("A", 50), ("B", 1)],
                      "more than 100": [("A", 100.01), ("B", 0)], "less than 0": [("A", 0), ("B", -1)], "three decimals": [("A", 50.001), ("B", 0)], "no name": [(" ", 0)],
                      "null name": [(None, 0)], "null percentage": [("A", None)], "a long name": [("x" * 11, 0)], "21 grades": [(f"G{i}", i) for i in range(21)]}.items():
        go(h, "negative", name, 400, "PUT", grades, as_body(bad))
    go(h, "negative", "null grade", 400, "PUT", grades, {"grades": [None]})
    go(boss, "security", "a teacher sets the grades", 403, "PUT", grades, as_body(scale))
    go(h, "negative", "an archived year", 409, "PUT", f"{grades}?yearId={a.old_year}", as_body(scale))
    go(h, "security", "the year of another school", 404, "PUT", f"{grades}?yearId={b.year}", as_body(scale))
    go(h, "security", "the year of another school", 404, "GET", f"{grades}?yearId={b.year}")
    record(api(grades, "PUT"), "consistency", "nothing changed by the wrong ones", as_body(scale)["grades"], boss.call("GET", grades)[1]["grades"])
    codes = [s for s, _ in parallel([lambda i=i: h.call("PUT", grades, as_body([("X", 50 + i), ("Y", 0)])) for i in range(8)])]
    record(api(grades, "PUT"), "concurrent", "8 at once: all fine, one set of grades stays", ([200] * 8, 2), (codes, len(boss.call("GET", grades)[1]["grades"])))
    go(h, "positive", "the grades again", 200, "PUT", grades, as_body(scale))

    # Create
    for field, value in (("examName", None), ("examName", " "), ("examName", "x" * 101), ("description", "x" * 501), ("startDate", None), ("endDate", None), ("startDate", "x"),
                         ("startDate", f"{TODAY.year}-03-31"), ("startDate", f"{TODAY.year + 1}-04-01"), ("endDate", f"{TODAY.year}-10-04"), ("endDate", "2206-10-20"),
                         ("classIds", []), ("classIds", [None]), ("classIds", [0]), ("academicYearId", 0)):
        go(h, "negative", f"wrong {field}", 400, "POST", base, {**body, field: value})
    go(h, "negative", "an archived year", 409, "POST", base, {**body, "academicYearId": a.old_year})
    go(h, "negative", "a year that does not exist", 404, "POST", base, {**body, "academicYearId": 99999999})
    go(h, "security", "the year of another school", 404, "POST", base, {**body, "academicYearId": b.year})
    go(h, "security", "one class of another school: nothing is saved", 404, "POST", base, {**body, "classIds": [ids["A"], b.classes["A"]]})
    go(boss, "security", "a class teacher creates an exam", 403, "POST", base, body)
    record(api(base, "POST"), "consistency", "nothing saved by the wrong ones", "0", sql(f"SELECT COUNT(*) FROM exams WHERE school_id = {a.id} AND exam_name = 'Mid-term exam'"))
    exam = go(h, "positive", "the Super Admin creates an exam", 201, "POST", base, body)["id"]
    e = f"{base}/{exam}"
    go(h, "negative", "the same name", 409, "POST", base, {**body, "examName": "mid-term EXAM"})
    every = go(root, "positive", "the IT admin, for every class, without a description", 201, "POST", base, {k: v for k, v in body.items() if k in ("startDate", "endDate")} | {"examName": "Final"})["id"]
    record(api(base, "POST"), "consistency", "every active class of the year", sql(f"SELECT COUNT(*) FROM school_classes WHERE academic_year_id = {a.year} AND status = 'ACTIVE'"),
           sql(f"SELECT COUNT(*) FROM exam_classes WHERE exam_id = {every}"))
    codes = [s for s, _ in parallel([lambda: h.call("POST", base, {**body, "examName": "Race"})] * 8)]
    record(api(base, "POST"), "concurrent", "the same exam 8 times: exactly one is saved", (1, 7), (codes.count(201), codes.count(409)))

    # A draft is only for the Super Admin
    klass, marks = lambda x: f"{e}/classes/{ids[x]}", lambda x, s: f"{e}/classes/{ids[x]}/subjects/{s}/marks"
    mine = lambda client: {x["examName"]: [(c["className"] + c["sectionName"], c["status"], c["classTeacher"]) for c in x["myClasses"]]
                           for x in go(client, "positive", "the exams", 200, "GET", base) if x["id"] in (exam, every)}
    record(api(base), "security", "teachers do not see drafts", ({}, {}), (mine(boss), mine(other)))
    found = next(x for x in go(h, "positive", "the exams", 200, "GET", base) if x["id"] == exam)
    record(api(base), "consistency", "the Super Admin does", ("Mid-term exam", "Half year", "DRAFT", 2, 0, []), tuple(found[k] for k in ("examName", "description", "status", "totalClasses", "lockedClasses", "myClasses")))
    out_of = lambda *items: {"subjects": [{"subjectId": s, "theoryMaxMarks": t, "theoryPassingMarks": tp, "practicalMaxMarks": p, "practicalPassingMarks": pp} for s, t, tp, p, pp in items]}
    both = out_of((maths, 50, 18, None, None), (science, 35, 12, 15, 5))
    go(boss, "security", "the class teacher and a draft", 403, "GET", klass("A"))
    go(boss, "security", "the class teacher and a draft", 403, "PUT", klass("A") + "/subjects", both)
    go(h, "negative", "not open yet", 409, "PUT", klass("A") + "/subjects", both)
    go(h, "positive", "the Super Admin may look", 200, "GET", klass("A"))
    go(boss, "security", "a class teacher opens the exam", 403, "POST", e + "/open")
    go(h, "positive", "open", 200, "POST", e + "/open")
    go(h, "negative", "open twice", 409, "POST", e + "/open")
    go(h, "negative", "an exam that does not exist", 404, "POST", f"{base}/99999999/open")
    record(api(base), "consistency", "the class teacher and a subject teacher now see it, with their classes",
           ({"Mid-term exam": [("ExamA", "OPEN", True)]}, {"Mid-term exam": [("ExamA", "OPEN", False), ("ExamB", "OPEN", True)]}, {"Mid-term exam": [("ExamA", "OPEN", False), ("ExamB", "OPEN", False)]}, {}),
           (mine(boss), mine(maths_t), mine(other), mine(stranger)))
    go(h, "negative", "a wrong year", 404, "GET", f"{base}?yearId={b.year}")
    record(api(base), "consistency", "no exams in the old year", [], go(boss, "positive", "the old year", 200, "GET", f"{base}?yearId={a.old_year}"))

    # What the subjects are out of
    setup = klass("A") + "/subjects"
    view = lambda client, x="A": go(client, "positive", "one class", 200, "GET", klass(x))
    first = view(boss)
    record(api(klass("A")), "consistency", "every subject, none in the exam yet", (True, False, [("Maths", False, 3, 0, False), ("Science", False, 3, 0, False), ("Sports", False, 3, 0, False)]),
           (first["canSetSubjects"], first["canLock"], [(s["subjectName"], s["inExam"], s["students"], s["entered"], s["canEnterMarks"]) for s in first["subjects"]]))
    go(other, "negative", "marks before the maximum marks are set", 409, "GET", marks("A", science))
    go(boss, "negative", "marks before the maximum marks are set", 409, "PUT", marks("A", maths), {"marks": [{"studentId": one, "theory": 1}]})
    go(boss, "negative", "lock before the maximum marks are set", 409, "POST", klass("A") + "/lock")
    for name, bad in {"no subjects": {"subjects": []}, "null subject": {"subjects": [None]}, "a subject of another class": out_of((b_maths, 50, 18, None, None)),
                      "a subject of another school": out_of((b.subject, 50, 18, None, None)), "a subject twice": out_of((maths, 50, 18, None, None), (maths, 60, 18, None, None)),
                      "neither theory nor practical": out_of((maths, None, None, None, None)), "without passing marks": out_of((maths, 50, None, None, None)),
                      "without maximum marks": out_of((maths, 50, 18, None, 5)), "passing more than the maximum": out_of((maths, 50, 50.5, None, None)), "maximum 0": out_of((maths, 0, 0, None, None)),
                      "negative passing marks": out_of((maths, 50, -1, None, None)), "maximum 1001": out_of((maths, 1000.01, 18, None, None)), "three decimals": out_of((maths, 50.005, 18, None, None)),
                      "no subject ID": out_of((None, 50, 18, None, None)), "text": out_of((maths, "x", 18, None, None))}.items():
        go(boss, "negative", name, 400, "PUT", setup, bad)
    for who, client in (("a subject teacher of the class", other), ("the class teacher of another class", maths_t), ("a teacher without the class", stranger)):
        go(client, "security", who, 403, "PUT", setup, both)
        go(client, "security", who, 403, "POST", klass("A") + "/lock")
    record(api(setup, "PUT"), "consistency", "nothing saved by the wrong ones", "0", sql(f"SELECT COUNT(*) FROM exam_subjects WHERE exam_id = {exam}"))
    go(boss, "positive", "the class teacher sets them", 200, "PUT", setup, both)
    now = view(boss)
    record(api(klass("A")), "consistency", "saved, sports has no exam", [("Maths", True, 50, 18, None, None, True), ("Science", True, 35, 12, 15, 5, True), ("Sports", False, None, None, None, None, False)],
           [(s["subjectName"], s["inExam"], s["theoryMaxMarks"], s["theoryPassingMarks"], s["practicalMaxMarks"], s["practicalPassingMarks"], s["canEnterMarks"]) for s in now["subjects"]])
    record(api(klass("A")), "security", "a subject teacher sees only their own subject", (False, False, ["Science"]), (lambda x: (x["canSetSubjects"], x["canLock"], [s["subjectName"] for s in x["subjects"]]))(view(other)))
    for path in (klass("A"), marks("A", maths), marks("A", science)):
        go(stranger, "security", "a teacher without the class", 403, "GET", path)
    go(boss, "security", "another class", 403, "GET", klass("B"))
    go(boss, "security", "a class that is not in the exam", 403, "GET", klass("C"))
    go(h, "negative", "a class that is not in the exam", 404, "GET", klass("C"))
    go(boss, "security", "an exam that does not exist", 403, "GET", f"{base}/99999999/classes/{ids['A']}")
    go(boss, "security", "the progress of all classes", 403, "GET", e)

    # Marks
    save = lambda client, name, status, s, *items, x="A": go(client, "positive" if status == 200 else "security" if status == 403 else "negative", name, status, "PUT", marks(x, s), {"marks": list(items)})
    m = lambda student, theory=None, **more: {"studentId": student, "theory": theory, **more}
    def sheet(s, client=None, x="A"):
        return go(client or h, "positive", "the marks of a subject", 200, "GET", marks(x, s))
    show = lambda s, client=None: [(r["rollNumber"], r["theory"], r["theoryAbsent"], r["practical"], r["practicalAbsent"], r["notApplicable"], r["complete"]) for r in sheet(s, client)["students"]]
    empty = [(r, None, False, None, False, False, False) for r in ("1", "2", "10")]
    record(api(marks("A", maths)), "consistency", "sorted by roll number, nothing entered", empty, show(maths, maths_t))
    save(other, "the teacher of another subject", 403, maths, m(one, 10))
    save(maths_t, "the teacher of another subject", 403, science, m(one, 10))
    save(stranger, "a teacher without the class", 403, maths, m(one, 10))
    go(other, "security", "the teacher of another subject", 403, "GET", marks("A", maths))
    go(h, "negative", "a subject of another class", 404, "GET", marks("A", b_maths))
    go(boss, "negative", "a subject that has no exam", 409, "GET", marks("A", sports))
    for name, item in {"more than the maximum": m(one, 50.01), "less than 0": m(one, -0.5), "three decimals": m(one, 10.125), "text": m(one, "x"), "marks and absent": m(one, 10, theoryAbsent=True),
                       "marks and not applicable": m(one, 10, notApplicable=True), "absent and not applicable": m(one, theoryAbsent=True, notApplicable=True), "practical of a subject without": m(one, 10, practical=1),
                       "practical absent of a subject without": m(one, 10, practicalAbsent=True), "a student of another class": m(in_b[0], 10), "a student of another school": m(b.students[0], 10),
                       "a student that does not exist": m(99999999, 10), "no student": m(None, 10), "a huge number": m(one, 1e300)}.items():
        save(maths_t, name, 400, maths, m(two, 20), item)
    save(maths_t, "a student twice", 400, maths, m(one, 10), m(one, 11))
    go(maths_t, "negative", "no marks", 400, "PUT", marks("A", maths), {"marks": []})
    go(maths_t, "negative", "null mark", 400, "PUT", marks("A", maths), {"marks": [None]})
    go(maths_t, "negative", "no body", 400, "PUT", marks("A", maths))
    record(api(marks("A", maths), "PUT"), "consistency", "all or nothing: the wrong ones saved nothing", empty, show(maths))
    answer = save(maths_t, "the subject teacher, half of the class", 200, maths, m(one, 42.5), m(two, 0))
    record(api(marks("A", maths), "PUT"), "consistency", "2 of 3 entered", (3, 2), (answer["students"], answer["entered"]))
    answer = save(boss, "the class teacher fills the rest, and sends all", 200, maths, m(one, 42.5), m(two, 0), m(ten, 50))
    rows = sheet(maths)["students"]
    record(api(marks("A", maths), "PUT"), "consistency", "complete. Who saved a mark stays correct", (3, ["Office", "Office", "Nobody"]), (answer["entered"], [r["savedBy"].split()[0] for r in rows]))
    record(api(marks("A", maths)), "boundary", "0 and the maximum are marks", [42.5, 0, 50], [r["theory"] for r in rows])
    save(other, "theory now, practical later", 200, science, m(one, 30), m(two, 11.5), m(ten, theoryAbsent=True))
    record(api(marks("A", science)), "consistency", "not complete without the practical", [False] * 3, [r["complete"] for r in sheet(science)["students"]])
    refused = go(boss, "negative", "lock with missing marks", 409, "POST", klass("A") + "/lock")
    record(api(klass("A") + "/lock", "POST"), "consistency", "says what is missing", "Marks are still missing: Science (3 students).", message(refused))
    go(boss, "negative", "no report cards before the lock", 409, "GET", klass("A") + "/results")
    go(boss, "negative", "no report cards before the lock", 409, "GET", f"{e}/students/{one}/report-card")
    save(other, "with the practical", 200, science, m(one, 30, practical=15), m(two, 11.5, practical=15), m(ten, theoryAbsent=True, practicalAbsent=True))
    save(other, "nothing for a student removes the marks", 200, science, m(one))
    record(api(marks("A", science), "PUT"), "consistency", "removed", empty[0], show(science)[0])
    save(other, "again", 200, science, m(one, 30, practical=15))
    record(api(klass("A")), "consistency", "ready to lock", (True, [3, 3, 0]), (lambda x: (x["canLock"], [s["entered"] for s in x["subjects"]]))(view(boss)))

    # Changing the maximum marks when there are marks
    go(boss, "negative", "a maximum below a saved mark", 409, "PUT", setup, out_of((maths, 49, 18, None, None), (science, 35, 12, 15, 5)))
    refused = go(boss, "negative", "a subject with marks is left out", 409, "PUT", setup, out_of((maths, 50, 18, None, None)))
    record(api(setup, "PUT"), "consistency", "says which", "Marks are already saved for Science. Please confirm that they are removed.", message(refused))
    go(boss, "negative", "the practical with marks is left out", 409, "PUT", setup, out_of((maths, 50, 18, None, None), (science, 35, 12, None, None)))
    go(boss, "positive", "a higher maximum", 200, "PUT", setup, out_of((maths, 60, 20, None, None), (science, 35, 12, 15, 5)))
    record(api(setup, "PUT"), "consistency", "the marks stay", [42.5, 0, 50], [r["theory"] for r in sheet(maths)["students"]])
    go(boss, "positive", "sports too", 200, "PUT", setup, out_of((maths, 50, 18, None, None), (science, 35, 12, 15, 5), (sports, None, None, 10, 0)))
    save(boss, "only a practical", 200, sports, m(one, practical=10), m(two, practicalAbsent=True), m(ten, notApplicable=True))
    record(api(marks("A", sports)), "consistency", "complete", [True] * 3, [r["complete"] for r in sheet(sports)["students"]])
    go(boss, "positive", "confirmed: science without the practical", 200, "PUT", setup + "?removeMarks=true", out_of((maths, 50, 18, None, None), (science, 35, 12, None, None), (sports, None, None, 10, 0)))
    record(api(setup, "PUT"), "consistency", "only the practical is gone", [("1", 30, False, None, False, False, True), ("2", 11.5, False, None, False, False, True), ("10", None, True, None, False, False, True)], show(science))
    go(boss, "positive", "the practical again", 200, "PUT", setup, out_of((maths, 50, 18, None, None), (science, 35, 12, 15, 5), (sports, None, None, 10, 0)))
    save(boss, "everything", 200, science, m(one, 30, practical=15), m(two, 11.5, practical=15), m(ten, theoryAbsent=True, practicalAbsent=True))

    # Progress
    progress = {c["sectionName"]: (c["status"], c["students"], c["subjects"], c["marksEntered"], c["marksExpected"]) for c in go(h, "positive", "the progress", 200, "GET", e)["classes"]}
    record(api(e), "consistency", "students, subjects and marks per class", {"A": ("OPEN", 3, 3, 9, 9), "B": ("OPEN", 2, 0, 0, 0)}, progress)
    go(h, "negative", "an exam that does not exist", 404, "GET", f"{base}/99999999")

    # Lock and results
    codes = [s for s, _ in parallel([lambda: boss.call("POST", klass("A") + "/lock")] * 6)]
    record(api(klass("A") + "/lock", "POST"), "concurrent", "6 times at once: exactly one locks", (1, 5), (codes.count(200), codes.count(409)))
    for who, client in (("the subject teacher", maths_t), ("the class teacher", boss), ("the Super Admin", h)):
        save(client, f"{who} after the lock", 409, maths, m(one, 1))
    go(boss, "negative", "the maximum marks after the lock", 409, "PUT", setup, both)
    record(api(marks("A", maths)), "consistency", "read-only", (False, "LOCKED"), (lambda x: (x["canEnterMarks"], x["status"]))(sheet(maths, maths_t)))
    record(api(base), "consistency", "locked in the list", ("LOCKED", 1), (lambda x: (x["myClasses"][0]["status"], x["lockedClasses"]))(next(x for x in boss.call("GET", base)[1] if x["id"] == exam)))
    results = go(boss, "positive", "the results of the class", 200, "GET", klass("A") + "/results")
    short = lambda r: (r["rollNumber"], r["totalMarks"], r["totalMaxMarks"], r["percentage"], r["grade"], r["result"])
    # 1: 42.5 + 45 + 10 of 110. 2: fails maths, science theory (11.5 < 12) and sports. 10: 50 + absent of 100, sports does not count
    expected = [("1", 97.5, 110, 88.64, "A2", "PASS"), ("2", 26.5, 110, 24.09, "E", "FAIL"), ("10", 50, 100, 50, "C", "FAIL")]
    record(api(klass("A") + "/results"), "consistency", "totals, percentage, grade and result", expected, [short(s) for s in results["students"]])
    record(api(klass("A") + "/results"), "consistency", "how many passed", (3, 1, 2), (results["totalStudents"], results["passed"], results["failed"]))
    record(api(klass("A") + "/results"), "consistency", "head: school, exam, class, class teacher, grades", (a.body["schoolName"], "Mid-term exam", "Exam", "A", a.ids["nobody"], as_body(scale)["grades"]),
           (lambda x: (x["school"]["schoolName"], x["examName"], x["classDetails"]["className"], x["classDetails"]["sectionName"], x["classTeacher"]["id"], x["grades"]))(results["header"]))
    card = go(boss, "positive", "one report card", 200, "GET", f"{e}/students/{ten}/report-card")
    record(api(f"{e}/students/{ten}/report-card"), "consistency", "the same as in the class", (results["header"], results["students"][2]), (card["header"], card["student"]))
    record(api(f"{e}/students/{ten}/report-card"), "consistency", "absent, and not applicable", [("PASS", 50, 50, False), ("FAIL", 0, 50, True), ("NOT_APPLICABLE", None, None, None)],
           [(s["result"], s["marks"], s["maxMarks"], s["theory"] and s["theory"]["absent"]) for s in card["student"]["subjects"]])
    record(api(f"{e}/students/{ten}/report-card"), "consistency", "admission number, date of birth, guardian", ("ADM-5010", "2015-06-12", "Suresh Patil"), tuple(card["student"][k] for k in ("admissionNumber", "dateOfBirth", "guardianName")))
    go(h, "positive", "the Super Admin", 200, "GET", f"{e}/students/{one}/report-card")
    for path in (klass("A") + "/results", f"{e}/students/{one}/report-card"):
        for who, client in (("a subject teacher", other), ("the class teacher of another class", maths_t), ("a teacher without the class", stranger)):
            go(client, "security", who, 403, "GET", path)
    go(boss, "security", "a student of another class", 403, "GET", f"{e}/students/{in_b[0]}/report-card")
    go(boss, "security", "a student of another school", 403, "GET", f"{e}/students/{b.students[0]}/report-card")
    go(h, "security", "a student of another school", 404, "GET", f"{e}/students/{b.students[0]}/report-card")

    # The grades when there are report cards
    refused = go(h, "negative", "other grades change the report cards", 409, "PUT", grades, as_body([("Pass", 33), ("Fail", 0)]))
    record(api(grades, "PUT"), "consistency", "says how many", "This also changes the grades on the report cards of 1 locked class. Please confirm the change.", message(refused))
    go(h, "positive", "the same grades again", 200, "PUT", grades, as_body(scale))
    go(h, "positive", "confirmed", 200, "PUT", grades + "?changeLockedResults=true", as_body([("Pass", 33), ("Fail", 0)]))
    record(api(grades, "PUT"), "consistency", "on the report cards", ["Pass", "Fail", "Pass"], [s["grade"] for s in boss.call("GET", klass("A") + "/results")[1]["students"]])
    sql(f"DELETE FROM grade_ranges WHERE academic_year_id = {a.year}")
    record(api(klass("A") + "/results"), "consistency", "a school without grades", ([], [None] * 3), (lambda x: (x["header"]["grades"], [s["grade"] for s in x["students"]]))(boss.call("GET", klass("A") + "/results")[1]))
    go(h, "positive", "the first grades need no confirmation", 200, "PUT", grades, as_body(scale))

    # Reopen
    for client in (boss, other):
        go(client, "security", "a teacher reopens", 403, "POST", klass("A") + "/reopen")
    go(h, "negative", "a class that is not locked", 409, "POST", klass("B") + "/reopen")
    go(h, "negative", "a class that is not in the exam", 404, "POST", klass("C") + "/reopen")
    go(h, "positive", "the Super Admin reopens", 200, "POST", klass("A") + "/reopen")
    go(boss, "negative", "no report card while it is open", 409, "GET", f"{e}/students/{one}/report-card")
    save(maths_t, "a correction", 200, maths, m(two, 40))
    go(boss, "positive", "lock again", 200, "POST", klass("A") + "/lock")
    record(api(klass("A") + "/results"), "consistency", "the corrected mark", 66.5, boss.call("GET", klass("A") + "/results")[1]["students"][1]["totalMarks"])

    # Students who move or leave
    move = lambda student, x, n: go(h, "positive", "a student changes class", 200, "PUT", f"{a.students_path}/{student}", a.student(5000 + n, firstName="Exam", lastName=f"S{n}",
                                    academicMapping={"academicYearId": a.year, "classId": ids[x], "rollNumber": f"M{n}"}))
    move(one, "B", 1)
    late = new_student(3, "A", "Late")
    go(h, "positive", "a student leaves the school", 200, "PATCH", f"{a.students_path}/{two}/status", {"status": "TRANSFERRED"})
    record(api(klass("A") + "/results"), "consistency", "the locked result keeps its students", {one, two, ten}, {s["studentId"] for s in boss.call("GET", klass("A") + "/results")[1]["students"]})
    go(boss, "positive", "the report card of the one who moved stays with the old class", 200, "GET", f"{e}/students/{one}/report-card")
    go(maths_t, "security", "not with the new one", 403, "GET", f"{e}/students/{one}/report-card")
    go(boss, "negative", "somebody who came after the lock has none", 404, "GET", f"{e}/students/{late}/report-card")
    go(maths_t, "positive", "class B", 200, "PUT", klass("B") + "/subjects", out_of((b_maths, 80, 28, None, None)))
    record(api(marks("B", b_maths)), "consistency", "the new class does not ask for their marks", set(in_b), {s["studentId"] for s in sheet(b_maths, x="B")["students"]})
    save(maths_t, "marks for them in the new class", 400, b_maths, m(one, 5), x="B")
    go(h, "positive", "reopen the old class", 200, "POST", klass("A") + "/reopen")
    record(api(marks("A", maths)), "consistency", "still has the ones who left, and the new one", {one, two, ten, late}, {s["studentId"] for s in sheet(maths)["students"]})
    record(api(marks("B", b_maths)), "consistency", "and class B still not", set(in_b), {s["studentId"] for s in sheet(b_maths, x="B")["students"]})
    go(boss, "negative", "the new one has no marks yet", 409, "POST", klass("A") + "/lock")
    for s in (maths, science, sports):
        save(boss, "the new one did not take the exam", 200, s, m(late, notApplicable=True))
    go(boss, "positive", "lock", 200, "POST", klass("A") + "/lock")
    record(api(klass("A") + "/results"), "boundary", "a student without any subject", (None, None, None, None, "NOT_APPLICABLE"), short(next(s for s in boss.call("GET", klass("A") + "/results")[1]["students"] if s["studentId"] == late))[1:])
    # Moves before the lock: the marks count in the new class only
    save(maths_t, "class B", 200, b_maths, m(in_b[0], 70), m(in_b[1], 80), x="B")
    third = {**body, "examName": "Unit exam", "classIds": [ids["B"], ids["C"]]}
    unit = go(h, "positive", "another exam", 201, "POST", base, third)["id"]
    go(h, "positive", "open", 200, "POST", f"{base}/{unit}/open")

    # Change the exam
    go(h, "positive", "another name, the same classes", 200, "PUT", e, {**body, "examName": "Half-yearly exam", "classIds": None})
    record(api(e, "PUT"), "consistency", "the classes stay", ("Half-yearly exam", ["A", "B"]), (lambda x: (x["examName"], [c["sectionName"] for c in x["classes"]]))(h.call("GET", e)[1]))
    refused = go(h, "negative", "a class with marks is taken out", 409, "PUT", e, {**body, "classIds": [ids["B"], ids["C"]]})
    record(api(e, "PUT"), "consistency", "says which", "Marks are already saved for Exam A. Please remove the marks first.", message(refused))
    record(api(e, "PUT"), "consistency", "nothing of it was saved", "Half-yearly exam", h.call("GET", e)[1]["examName"])
    go(h, "positive", "one more class", 200, "PUT", e, {**body, "classIds": [ids["A"], ids["B"], ids["C"], ids["C"]]})
    go(h, "positive", "and out again", 200, "PUT", e, body)
    go(h, "negative", "the name of another exam", 409, "PUT", e, {**body, "examName": "final"})
    go(h, "security", "a class of another school", 404, "PUT", e, {**body, "classIds": [ids["A"], ids["B"], b.classes["A"]]})
    go(h, "negative", "an exam that does not exist", 404, "PUT", f"{base}/99999999", body)
    for field, value in (("examName", ""), ("startDate", None), ("endDate", f"{TODAY.year}-10-01"), ("classIds", [])):
        go(h, "negative", f"wrong {field}", 400, "PUT", e, {**body, field: value})
    go(h, "negative", "delete an exam with marks", 409, "DELETE", e)
    go(boss, "security", "a teacher deletes", 403, "DELETE", e)
    go(boss, "security", "a teacher changes", 403, "PUT", e, body)

    # The number of database calls
    count(h, "GET", base)
    count(h, "GET", e)
    count(maths_t, "GET", klass("B"))
    count(maths_t, "PUT", klass("B") + "/subjects", out_of((b_maths, 80, 28, None, None)))
    count(maths_t, "GET", marks("B", b_maths))
    count(maths_t, "PUT", marks("B", b_maths), {"marks": [m(in_b[0], 71), m(in_b[1], 79)]})
    count(maths_t, "POST", klass("B") + "/lock")
    count(maths_t, "GET", klass("B") + "/results")
    count(maths_t, "GET", f"{e}/students/{in_b[0]}/report-card")
    count(h, "POST", klass("B") + "/reopen")
    count(h, "GET", grades)
    count(h, "PUT", e, body)

    # The same moment
    u = f"{base}/{unit}/classes/{ids['B']}"
    go(maths_t, "positive", "the unit exam", 200, "PUT", u + "/subjects", out_of((b_maths, 80, 28, None, None)))
    members = [s["studentId"] for s in go(maths_t, "positive", "its students", 200, "GET", f"{u}/subjects/{b_maths}/marks")["students"]]
    record(api(marks("B", b_maths)), "consistency", "in a new exam the one who moved is in the new class", {*in_b, one}, set(members))
    broken, codes = 0, set()
    for i in range(12):
        full = {"marks": [m(s, 10 + i) for s in members]}
        maths_t.call("PUT", f"{u}/subjects/{b_maths}/marks", full)
        codes |= {s for s, _ in parallel([lambda: maths_t.call("POST", u + "/lock"),
                                         lambda: other.call("PUT", f"{u}/subjects/{b_maths}/marks", {"marks": [m(members[0])]}),
                                         lambda: maths_t.call("PUT", u + "/subjects", out_of((b_maths, 5, 1, None, None))),
                                         lambda: h.call("PUT", f"{base}/{unit}", third),
                                         lambda: other.call("PUT", f"{u}/subjects/{b_maths}/marks", full)])}
        broken += sql(f"""SELECT COUNT(*) FROM exam_classes ec JOIN exam_subjects x ON x.exam_id = ec.exam_id AND x.class_id = ec.class_id
            WHERE ec.exam_id = {unit} AND ec.status = 'LOCKED' AND (SELECT COUNT(*) FROM exam_marks mk WHERE mk.exam_subject_id = x.id) < {len(members)}""") != "0"
        h.call("POST", u + "/reopen")
    record("all APIs", "concurrent", "lock, marks, maximum and exam at once: never a locked class with missing marks, no 5xx", (0, True), (broken, max(codes) < 500), codes)
    gone, codes = 0, set()
    for i in range(8):
        x = h.call("POST", base, {**third, "examName": f"Delete {i}"})[1]["id"]
        h.call("POST", f"{base}/{x}/open")
        k = f"{base}/{x}/classes/{ids['B']}"
        maths_t.call("PUT", k + "/subjects", out_of((b_maths, 80, 28, None, None)))
        pair = [s for s, _ in parallel([lambda: h.call("DELETE", f"{base}/{x}"), lambda: maths_t.call("PUT", f"{k}/subjects/{b_maths}/marks", {"marks": [m(members[0], 5)]})])]
        gone += pair not in ([204, 403], [409, 200])
        codes |= set(pair)
    record(api(e, "DELETE"), "concurrent", "delete and the first mark at once: one of them wins", 0, gone, codes)
    if LOG:
        count(h, "POST", base, {**third, "examName": "Counted"})
        x = next(x["id"] for x in h.call("GET", base)[1] if x["examName"] == "Counted")
        count(h, "POST", f"{base}/{x}/open")
        count(h, "DELETE", f"{base}/{x}")
    go(h, "positive", "delete the exam of every class", 204, "DELETE", f"{base}/{every}")
    go(h, "negative", "delete twice", 404, "DELETE", f"{base}/{every}")

    # The next year gets the grades, not the exams. An archived year can only be read.
    sql(f"CALL prepare_academic_year({a.id}, '2050-2051', '2050-51', '2050-04-01', '2051-03-31', NULL)")
    nxt = int(sql(f"SELECT id FROM academic_years WHERE school_id = {a.id} AND year_name = '2050-2051'"))
    record("prepare_academic_year", "consistency", "the grades are copied", as_body(scale)["grades"], go(boss, "positive", "the next year", 200, "GET", f"{grades}?yearId={nxt}")["grades"])
    record("prepare_academic_year", "consistency", "exams are not", [], go(h, "positive", "the next year", 200, "GET", f"{base}?yearId={nxt}"))
    go(h, "positive", "an exam for the next year", 201, "POST", base, {"academicYearId": nxt, "examName": "Mid-term exam", "startDate": "2050-10-01", "endDate": "2050-10-01"})
    sql(f"UPDATE academic_years SET status = 'ARCHIVED' WHERE id = {a.year}")
    for client, method, path, data in ((h, "PUT", e, body), (h, "DELETE", e, None), (h, "POST", klass("A") + "/reopen", None), (maths_t, "PUT", marks("B", b_maths), {"marks": [m(in_b[0], 1)]}),
                                       (maths_t, "PUT", klass("B") + "/subjects", out_of((b_maths, 80, 28, None, None))), (maths_t, "POST", klass("B") + "/lock", None), (h, "PUT", f"{grades}?yearId={a.year}", as_body(scale))):
        go(client, "negative", "an archived year cannot be changed", 409, method, path, data)
    go(boss, "positive", "but read", 200, "GET", klass("A") + "/results")
    record(api(klass("B")), "consistency", "no buttons", (False, False), (lambda x: (x["canSetSubjects"], x["canLock"]))(view(maths_t, "B")))
    sql(f"UPDATE academic_years SET status = 'CURRENT' WHERE id = {a.year}")

    # Another class teacher, without the module, and without the role
    record("GET /api/v1/users/me", "consistency", "examination enabled", True, boss.call("GET", "/api/v1/users/me")[1]["examinationEnabled"])
    patch = f"{a.academics}/classes/{ids['A']}/class-teacher"
    go(h, "positive", "another class teacher", 200, "PATCH", patch, {"teacherId": a.ids["teacher"]})
    go(boss, "security", "the old class teacher at once has no access", 403, "GET", klass("A") + "/results")
    go(other, "positive", "the new one has", 200, "GET", klass("A") + "/results")
    go(h, "positive", "back", 200, "PATCH", patch, {"teacherId": a.ids["nobody"]})
    sql(f"UPDATE school_module_mapping SET status = 'INACTIVE' WHERE school_id = {a.id} AND module_id = (SELECT id FROM modules WHERE module_key = 'EXAMINATION')")
    for client, method, path, data in ((h, "GET", base, None), (h, "POST", base, body), (boss, "GET", klass("A"), None), (boss, "GET", klass("A") + "/results", None), (maths_t, "PUT", marks("B", b_maths), {"marks": [m(in_b[0], 1)]}), (h, "PUT", grades, as_body(scale))):
        go(client, "security", "the school has not purchased the module", 403, method, path, data)
    record("GET /api/v1/users/me", "consistency", "examination not enabled", False, boss.call("GET", "/api/v1/users/me")[1]["examinationEnabled"])
    sql(f"UPDATE school_module_mapping SET status = 'ACTIVE' WHERE school_id = {a.id}")
    held = f"user_id = {a.ids['head']} AND role_id = {a.roles['Super Admin']}"
    sql(f"UPDATE user_role_mapping SET status = 'INACTIVE' WHERE {held}")
    for method, path, data in (("POST", base, body), ("PUT", grades, as_body(scale)), ("POST", klass("A") + "/reopen", None), ("GET", klass("A"), None), ("PUT", marks("B", b_maths), {"marks": [m(in_b[0], 1)]})):
        go(h, "security", "the Super Admin role was taken away", 403, method, path, data)
    sql(f"UPDATE user_role_mapping SET status = 'ACTIVE' WHERE {held}")


# --------------------------------------------------------------- promotion
def promotion(root, b):
    """In a school of its own, because it changes the academic year."""
    print("\nPromotion: the class teacher sends the class, the Super Admin approves, the students move")
    c = School(root, "c")
    h, boss, stranger, office = c.head, c.teacher, c.nobody, c.office
    base = f"/api/v1/promotions/school/{c.id}"
    api = lambda path, method="GET": f"{method} {template(path)}"
    row = lambda query: [tuple(line.split("\t")) for line in sql(query).splitlines()]
    def class_id(name, section, year=None):
        found = sql(f"SELECT id FROM school_classes WHERE academic_year_id = {year or c.year} AND class_name = '{name}' AND section_name <=> {repr(section) if section else 'NULL'}")
        return int(found)
    def new_class(name, section, teacher="teacher", **more):
        go(h, "positive", "a class", 201, "POST", c.academics + "/classes", c.class_body(section, className=name, classTeacherId=teacher and c.ids[teacher], **more))
        return class_id(name, section)
    def new_student(n, klass, year=None, roll=None, status=201, **more):
        return go(h, "positive", "a student", status, "POST", c.students_path, c.student(n, academicMapping={
            "academicYearId": year or c.year, "classId": klass, "rollNumber": roll or str(n)}, **more)).get("id")
    a5, b5 = c.classes["A"], c.classes["B"]
    new_class("Class 6", "A"), new_class("Class 6", "B")
    ten = new_class("Class 10", None, "nobody")
    empty = new_class("Empty", None)
    path = lambda klass, end="": f"{base}/classes/{klass}{end}"
    see = lambda client, klass: go(client, "positive", "the class", 200, "GET", path(klass))
    def send(client, name, status, klass, body):
        return go(client, "positive" if status == 200 else "security" if status == 403 else "negative", name, status, "PUT", path(klass, "/request"), body)
    def approve(client, name, status, klass, body):
        return go(client, "positive" if status == 200 else "security" if status == 403 else "negative", name, status, "POST", path(klass, "/approve"), body)
    numbers = lambda x: tuple(x[k] for k in ("promoted", "repeated", "left", "passedOut", "withoutDecision", "alreadyInNewYear"))
    def state():
        return (sql(f"SELECT COUNT(*) FROM student_academic_mapping WHERE school_id = {c.id}"), sql(f"SELECT GROUP_CONCAT(id, status ORDER BY id) FROM students WHERE school_id = {c.id}"),
                sql(f"SELECT GROUP_CONCAT(id, IFNULL(promotion_status, '-') ORDER BY id) FROM school_classes WHERE school_id = {c.id}"))

    # The next year is not there yet
    first = see(boss, a5)
    record(api(path(a5)), "boundary", "no next year yet", (None, [], False, False, None, 1), (first["nextYear"], first["nextClasses"], first["canRequest"], first["canApprove"], first["status"], first["openExams"]))
    send(boss, "the next year is not prepared", 409, a5, {"nextClassId": 1})
    approve(h, "the next year is not prepared", 409, a5, {"lastClass": True})
    sql(f"CALL prepare_academic_year({c.id}, '2027-2028', '2027-28', '{TODAY.year + 1}-04-01', '{TODAY.year + 2}-03-31', NULL)")
    nxt = int(sql(f"SELECT id FROM academic_years WHERE school_id = {c.id} AND year_name = '2027-2028'"))
    record("prepare_academic_year", "consistency", "a new year starts without promotions", "0", sql(f"SELECT COUNT(promotion_status) FROM school_classes WHERE academic_year_id = {nxt}"))
    n5a, n5b, n6a, n6b, n10 = (class_id(n, s, nxt) for n, s in (("Class 5", "A"), ("Class 5", "B"), ("Class 6", "A"), ("Class 6", "B"), ("Class 10", None)))

    # Results: 0 passes, 1 fails, 2 is absent, 3 and 4 pass, 5 does not take the subject
    pupils = c.students
    m = f"{c.exams}{c.exam_class}"
    go(boss, "positive", "marks", 200, "PUT", f"{m}/subjects/{c.subject}/marks", {"marks": [
        {"studentId": pupils[0], "theory": 40}, {"studentId": pupils[1], "theory": 10}, {"studentId": pupils[2], "theoryAbsent": True},
        {"studentId": pupils[3], "theory": 18}, {"studentId": pupils[4], "theory": 50}, {"studentId": pupils[5], "notApplicable": True}]})
    view = see(boss, a5)
    record(api(path(a5)), "consistency", "no results before the marks are locked: everybody starts as promoted", (None, 1, [(None, None, "PROMOTE")] * 6),
           (view["exam"], view["openExams"], [(s["examResult"], s["percentage"], s["decision"]) for s in view["students"]]))
    go(boss, "positive", "lock", 200, "POST", m + "/lock")
    view = see(boss, a5)
    record(api(path(a5)), "consistency", "with the results; who failed has no decision", [("PASS", 80, "PROMOTE"), ("FAIL", 20, None), ("FAIL", 0, None), ("PASS", 36, "PROMOTE"), ("PASS", 100, "PROMOTE"), ("NOT_APPLICABLE", None, "PROMOTE")],
           [(s["examResult"], s["percentage"], s["decision"]) for s in view["students"]])
    record(api(path(a5)), "consistency", "class, teacher, years and exam", ("Class 5", "A", c.ids["teacher"], nxt, "2027-2028", "Yearly exam", 0, True, False),
           (view["classDetails"]["className"], view["classDetails"]["sectionName"], view["classTeacher"]["id"], view["nextYear"]["academicYearId"], view["nextYear"]["yearName"], view["exam"]["examName"], view["openExams"], view["canRequest"], view["canApprove"]))
    record(api(path(a5)), "consistency", "the classes of the next year with their capacity", [("Class 10", None, 40, 0), ("Class 5", "A", 40, 0), ("Class 5", "B", 40, 0), ("Class 6", "A", 40, 0), ("Class 6", "B", 40, 0), ("Empty", None, 40, 0)],
           sorted((x["className"], x["sectionName"], x["capacity"], x["students"]) for x in view["nextClasses"]))
    record(api(path(a5)), "security", "what the Super Admin may do", (False, True), (lambda x: (x["canRequest"], x["canApprove"]))(see(h, a5)))
    record(api(path(a5)), "security", "the IT admin too", (False, True), (lambda x: (x["canRequest"], x["canApprove"]))(see(root, a5)))

    # Who may do what
    for who, client in (("another teacher", stranger), ("the office", office)):
        for klass in (a5, 99999999, b.classes["A"]):
            go(client, "security", who, 403, "GET", path(klass))
            send(client, who, 403, klass, {"nextClassId": n6a})
        approve(client, who, 403, a5, {"nextClassId": n6a})
        go(client, "security", who, 403, "POST", path(a5, "/return"), {"reason": "x"})
        go(client, "security", who, 403, "GET", base + "/requests")
    approve(boss, "the class teacher approves the own class", 403, a5, {"nextClassId": n6a})
    go(boss, "security", "the class teacher returns it", 403, "POST", path(a5, "/return"), {"reason": "x"})
    go(boss, "security", "the class teacher and all classes", 403, "GET", base + "/requests")
    go(boss, "security", "the class teacher of another class", 403, "GET", path(ten))
    go(boss, "security", "the class of the next year", 403, "GET", path(n5a))
    send(h, "the Super Admin is not the class teacher", 403, a5, {"nextClassId": n6a})
    go(h, "negative", "a class that does not exist", 404, "GET", path(99999999))
    go(h, "security", "a class of another school", 404, "GET", path(b.classes["A"]))
    go(h, "security", "another school in the URL", 403, "GET", f"/api/v1/promotions/school/{b.id}/requests")
    go(root, "negative", "a school that does not exist", 404, "GET", "/api/v1/promotions/school/99999999/requests")
    sql(f"UPDATE school_module_mapping sm JOIN modules md ON md.id = sm.module_id SET sm.status = 'INACTIVE' WHERE sm.school_id = {c.id} AND md.module_key = 'STUDENT_MGMT'")
    go(boss, "security", "the school has no student module", 403, "GET", path(a5))
    send(boss, "the school has no student module", 403, a5, {"nextClassId": n6a})
    approve(h, "the school has no student module", 403, a5, {"nextClassId": n6a})
    sql(f"UPDATE school_module_mapping sm JOIN modules md ON md.id = sm.module_id SET sm.status = 'ACTIVE' WHERE sm.school_id = {c.id} AND md.module_key = 'STUDENT_MGMT'")

    # Wrong requests
    before = state()
    x = lambda student, decision=None, klass=None: {"studentId": student, "decision": decision, "nextClassId": klass}
    in_b = new_student(701, b5)
    before = state()
    wrong = {"nothing": {}, "a class and last class": {"nextClassId": n6a, "lastClass": True}, "class 0": {"nextClassId": 0}, "text": {"nextClassId": "x"},
             "a class of this year": {"nextClassId": class_id("Class 6", "A")}, "a class of another school": {"nextClassId": b.classes["A"]}, "a class that does not exist": {"nextClassId": 99999999},
             "the same class": {"nextClassId": n5a}, "another section of the same class": {"nextClassId": n5b},
             **{name: {"nextClassId": n6a, "exceptions": items} for name, items in {
                 "null exception": [None], "no student ID": [x(None, "LEFT")], "student 0": [x(0, "LEFT")], "a wrong decision": [x(pupils[0], "HACKED")], "a student twice": [x(pupils[0], "LEFT"), x(pupils[0])],
                 "a student of another class": [x(in_b, "LEFT")], "a student of another school": [x(b.students[0], "LEFT")], "a student that does not exist": [x(99999999, "LEFT")],
                 "the teacher repeats a student": [x(pupils[0], "REPEAT")], "the teacher repeats a student who failed": [x(pupils[1], "REPEAT")], "the teacher promotes a student who failed": [x(pupils[1], "PROMOTE")],
                 "the teacher passes out a student who failed": [x(pupils[2], "PASSED_OUT")], "left, with a class": [x(pupils[0], "LEFT", n6a)], "no decision, with a class": [x(pupils[0], None, n6a)],
                 "promoted to the same class": [x(pupils[0], "PROMOTE", n5b)], "promoted to a class of another school": [x(pupils[0], "PROMOTE", b.classes["A"])], "1001 students": [x(i, "LEFT") for i in range(1, 1002)]}.items()}}
    for name, body in wrong.items():
        send(boss, name, 400, a5, body)
        if "the teacher" not in name:
            approve(h, name + ", without a request", 400, a5, {("decisions" if k == "exceptions" else k): v for k, v in body.items()})
    go(boss, "negative", "no body", 400, "PUT", path(a5, "/request"))
    send(boss, "a class without students", 409, empty, {"nextClassId": n6a})
    send(boss, "the class of the next year", 403, n5a, {"nextClassId": n6a})
    approve(h, "the class of the next year", 409, n5a, {"nextClassId": n6a})
    go(h, "negative", "return without a request", 409, "POST", path(a5, "/return"), {"reason": "x"})
    record(api(path(a5, "/request"), "PUT"), "consistency", "the wrong ones changed nothing", before, state())

    # The request
    before = state()[:2]
    stamps = sql(f"SELECT MAX(updated_at) FROM student_academic_mapping WHERE class_id = {a5}")
    answer = send(boss, "the class teacher sends the class", 200, a5, {"nextClassId": n6a, "exceptions": [x(pupils[3], "LEFT"), x(pupils[4]), x(pupils[5], "PROMOTE", n6b)]})
    record(api(path(a5, "/request"), "PUT"), "consistency", "the numbers", (2, 0, 1, 0, 3, 0), numbers(answer))
    record(api(path(a5, "/request"), "PUT"), "consistency", "nobody has moved, and the rows do not look changed", (before, stamps), (state()[:2], sql(f"SELECT MAX(updated_at) FROM student_academic_mapping WHERE class_id = {a5}")))
    view = see(h, a5)
    record(api(path(a5)), "consistency", "the Super Admin sees it", ("REQUESTED", "Teacher Test", None, [("PROMOTE", n6a), (None, None), (None, None), ("LEFT", None), (None, None), ("PROMOTE", n6b)]),
           (view["status"], view["requestedBy"], view["decidedAt"], [(s["decision"], s["nextClassId"]) for s in view["students"]]))
    listed = {(s["className"], s["sectionName"]): s for s in go(h, "positive", "every class", 200, "GET", base + "/requests")}
    record(api(base + "/requests"), "consistency", "every class, also those without a request", [("Class 10", None, None, 0, 0), ("Class 5", "A", "REQUESTED", 6, 0), ("Class 5", "B", None, 1, 0), ("Class 6", "A", None, 0, 0), ("Class 6", "B", None, 0, 0), ("Empty", None, None, 0, 0)],
           sorted(((k[0], k[1], s["status"], s["students"], s["alreadyInNewYear"]) for k, s in listed.items()), key=str) and
           sorted(((k[0], k[1], s["status"], s["students"], s["alreadyInNewYear"]) for k, s in listed.items()), key=lambda r: (r[0], r[1] or "")))
    record(api(base + "/requests"), "boundary", "the old year has no classes", [], go(h, "positive", "the old year", 200, "GET", f"{base}/requests?yearId={c.old_year}"))
    go(h, "security", "the year of another school", 404, "GET", f"{base}/requests?yearId={b.year}")
    go(h, "negative", "year 0", 400, "GET", f"{base}/requests?yearId=0")

    # Return, correct, and an old screen
    for name, reason in (("null", None), ("empty", " "), ("301 characters", "x" * 301)):
        go(h, "negative", f"reason: {name}", 400, "POST", path(a5, "/return"), {"reason": reason})
    go(h, "positive", "send it back", 200, "POST", path(a5, "/return"), {"reason": "  Check   the sections "})
    go(h, "negative", "send it back twice", 409, "POST", path(a5, "/return"), {"reason": "x"})
    back = see(boss, a5)
    record(api(path(a5)), "consistency", "the class teacher sees why, and what was sent", ("RETURNED", "Check the sections", "Head Test", True, "LEFT"), (back["status"], back["note"], back["decidedBy"], back["canRequest"], back["students"][3]["decision"]))
    approve(h, "with the time of the returned request", 409, a5, {"requestedAt": view["requestedAt"], "decisions": []})
    send(boss, "sent again", 200, a5, {"nextClassId": n6a, "exceptions": [x(pupils[3], "LEFT")]})
    now = see(h, a5)
    record(api(path(a5)), "consistency", "the reason is gone", ("REQUESTED", None, None), (now["status"], now["note"], now["decidedBy"]))
    every = [x(p, "PROMOTE", n6a) for p in pupils]
    approve(h, "an old screen", 409, a5, {"requestedAt": view["requestedAt"], "decisions": every})
    approve(h, "without the time", 409, a5, {"decisions": every})
    go(h, "negative", "the time is no time", 400, "POST", path(a5, "/approve"), {"requestedAt": "yesterday"})
    ok = {"requestedAt": now["requestedAt"]}
    approve(h, "a new class for everybody, although there is a request", 400, a5, {**ok, "nextClassId": n6b})
    refused = approve(h, "two failed students have no decision", 409, a5, ok)
    record(api(path(a5, "/approve"), "POST"), "consistency", "the message names them", True, "Patil2" in refused["message"] and "Patil3" in refused["message"])
    approve(h, "one has none", 409, a5, {**ok, "decisions": [x(pupils[1], "REPEAT")]})
    approve(h, "promoted without a class", 400, a5, {**ok, "decisions": [x(pupils[1], "PROMOTE"), x(pupils[2], "REPEAT")]})
    record(api(path(a5, "/approve"), "POST"), "consistency", "still nobody has moved", before, state()[:2])

    # A new student, one who was placed by hand, and one who leaves, all after the request
    late = new_student(702, a5)
    placed = new_student(703, a5)
    send(boss, "sent again with both", 200, a5, {"nextClassId": n6a, "exceptions": [x(pupils[3], "LEFT")]})
    go(h, "positive", "placed in the new year by hand", 200, "PUT", f"{c.students_path}/{placed}", c.student(703, academicMapping={"academicYearId": nxt, "classId": n6b, "rollNumber": "1"}))
    later = new_student(704, a5)
    gone = new_student(705, a5)
    go(h, "positive", "somebody left", 200, "PATCH", f"{c.students_path}/{gone}/status", {"status": "INACTIVE"})
    mover = new_student(706, b5)
    send(boss, "class B is sent as well", 200, b5, {"nextClassId": n6b})
    go(h, "positive", "a student with a decision changes class", 200, "PUT", f"{c.students_path}/{mover}", c.student(706, academicMapping={"academicYearId": c.year, "classId": a5, "rollNumber": "706"}))
    record("PUT /api/v1/students/school/{id}/{id}", "consistency", "the decision of the old class is gone", [("NULL", "NULL")], row(f"SELECT promotion_decision, next_class_id FROM student_academic_mapping WHERE student_id = {mover}"))
    go(h, "positive", "a student is only corrected", 200, "PUT", f"{c.students_path}/{late}", c.student(702, academicMapping={"academicYearId": c.year, "classId": a5, "rollNumber": "7020"}))
    now = see(h, a5)
    shown = {s["studentId"]: (s["decision"], s["nextClassId"], s["newClassId"]) for s in now["students"]}
    record(api(path(a5)), "consistency", "new students have no decision, who is placed has a class, who left is gone", (("PROMOTE", n6a, None), (None, None, n6b), (None, None, None), (None, None, None), False),
           (shown[late], shown[placed], shown[later], shown[mover], gone in shown))
    ok = {"requestedAt": now["requestedAt"]}
    rest = [x(pupils[1], "REPEAT"), x(pupils[2], "PROMOTE", n6b), x(later, "PASSED_OUT"), x(mover, "PROMOTE", n6a)]
    approve(h, "somebody who is already in the new year", 400, a5, {**ok, "decisions": rest + [x(placed, "LEFT")]})
    approve(h, "somebody who left", 400, a5, {**ok, "decisions": rest + [x(gone, "LEFT")]})
    go(h, "positive", "a class of the next year becomes inactive", 200, "PUT", f"{c.academics}/classes/{n6a}", {**c.class_body("A", className="Class 6"), "status": "INACTIVE"})
    approve(h, "the new class is inactive", 400, a5, {**ok, "decisions": rest})
    approve(h, "the new class of the request is inactive", 409, a5, {**ok, "decisions": rest[:3] + [x(mover, "LEFT")]})
    go(h, "positive", "and active again", 200, "PUT", f"{c.academics}/classes/{n6a}", {**c.class_body("A", className="Class 6"), "status": "ACTIVE"})

    # The marks are opened again, and a student who had passed now fails
    go(h, "positive", "open the marks", 200, "POST", m + "/reopen")
    for student in (late, placed, later, mover):
        go(boss, "positive", "marks for the new students", 200, "PUT", f"{m}/subjects/{c.subject}/marks", {"marks": [{"studentId": student, "theory": 30}]})
    go(boss, "positive", "a lower mark", 200, "PUT", f"{m}/subjects/{c.subject}/marks", {"marks": [{"studentId": pupils[0], "theory": 5}]})
    go(boss, "positive", "lock", 200, "POST", m + "/lock?changeLockedResults=true")
    refused = approve(h, "a student failed after the request", 409, a5, {**ok, "decisions": rest})
    record(api(path(a5, "/approve"), "POST"), "consistency", "the message names only this one", True, "Patil1." in refused["message"])

    # Approve, eight times at once
    marks = sql("SELECT SUM(CRC32(CONCAT_WS('|', student_id, theory_marks))) FROM exam_marks WHERE school_id = %d" % c.id)
    old_rows = lambda: sql(f"SELECT GROUP_CONCAT(student_id, '|', class_id, '|', IFNULL(roll_number, '-'), '|', status ORDER BY id) FROM student_academic_mapping WHERE academic_year_id = {c.year} AND school_id = {c.id}")
    old = old_rows()
    count(h, "GET", path(a5))
    count(h, "GET", base + "/requests")
    codes = [s for s, _ in parallel([lambda: h.call("POST", path(a5, "/approve"), {**ok, "decisions": rest + [x(pupils[0], "REPEAT", n5b)]})] * 8)]
    record(api(path(a5, "/approve"), "POST"), "concurrent", "approved 8 times at once: exactly one works", (1, 7), (codes.count(200), codes.count(409)))
    record(api(path(a5, "/approve"), "POST"), "consistency", "everybody has the right class, without a roll number", sorted([
        (pupils[0], n5b, "NULL"), (pupils[1], n5a, "NULL"), (pupils[2], n6b, "NULL"), (pupils[4], n6a, "NULL"), (pupils[5], n6a, "NULL"), (late, n6a, "NULL"), (placed, n6b, "1"), (mover, n6a, "NULL")]),
        sorted((int(s), int(k), r) for s, k, r in row(f"SELECT student_id, class_id, roll_number FROM student_academic_mapping WHERE academic_year_id = {nxt}")))
    record(api(path(a5, "/approve"), "POST"), "consistency", "who left or passed out", {(str(pupils[3]), "TRANSFERRED"), (str(later), "PASSED_OUT"), (str(gone), "INACTIVE")}, set(row(f"SELECT id, status FROM students WHERE school_id = {c.id} AND status <> 'ACTIVE'")))
    record(api(path(a5, "/approve"), "POST"), "consistency", "the old class, roll numbers and marks stay", (old, marks), (old_rows(), sql("SELECT SUM(CRC32(CONCAT_WS('|', student_id, theory_marks))) FROM exam_marks WHERE school_id = %d" % c.id)))
    done = see(boss, a5)
    shown = {s["studentId"]: (s["decision"], s["newClassId"]) for s in done["students"]}
    record(api(path(a5)), "consistency", "the screen still shows what was decided", ("APPROVED", "Head Test", False, False, ("LEFT", None), ("PASSED_OUT", None), ("REPEAT", n5a), ("REPEAT", n5b)),
           (done["status"], done["decidedBy"], done["canRequest"], done["canApprove"], shown[pupils[3]], shown[later], shown[pupils[1]], shown[pupils[0]]))
    send(boss, "sent after the approval", 409, a5, {"nextClassId": n6a})
    approve(h, "approved again", 409, a5, {"nextClassId": n6a})
    go(h, "negative", "returned after the approval", 409, "POST", path(a5, "/return"), {"reason": "x"})
    dues = c.account(pupils[0])
    go(h, "positive", "the fees of the old year are still there", 200, "GET", f"{c.fees}/students/{pupils[0]}")
    structure = int(sql(f"SELECT id FROM fee_structures WHERE class_id = {n5a}"))
    go(h, "positive", "fees of the new year can be assigned at once", 200, "POST", c.fees + "/assignments", {"studentIds": [pupils[1]], "academicYearId": nxt, "feeStructureId": structure})
    go(h, "positive", "one student is corrected afterwards", 200, "PUT", f"{c.students_path}/{pupils[0]}", c.student(1, academicMapping={"academicYearId": nxt, "classId": n6a, "rollNumber": "9"}))

    # The last class: everybody passes out. Directly by the Super Admin, without a request.
    last = [new_student(720 + i, ten) for i in range(3)]
    answer = approve(h, "the last class, without a request", 200, ten, {"lastClass": True, "decisions": [x(last[0], "REPEAT")]})
    record(api(path(ten, "/approve"), "POST"), "consistency", "the numbers, and one repeats in the same class", ((0, 1, 0, 2, 0, 0), [(str(last[0]), str(n10))]),
           (numbers(answer), row(f"SELECT student_id, class_id FROM student_academic_mapping WHERE academic_year_id = {nxt} AND student_id >= {last[0]}")))

    # Everybody passes out or left: nobody is added. And the teacher corrects while the Super Admin approves.
    solo = new_class("Class 12", None)
    only = new_student(730, solo)
    for r in range(6):
        send(boss, "class 12", 200, solo, {"lastClass": True})
        at = see(h, solo)["requestedAt"]
        answers = parallel([lambda: h.call("POST", path(solo, "/approve"), {"requestedAt": at}), lambda: boss.call("PUT", path(solo, "/request"), {"lastClass": True, "exceptions": [x(only, "LEFT")]}),
                            lambda: h.call("PUT", f"{c.students_path}/{only}", c.student(730, academicMapping={"academicYearId": c.year, "classId": solo, "rollNumber": "730"}))])
        got = [s for s, _ in answers]
        record(api(path(solo, "/approve"), "POST"), "concurrent", "approve, correct and edit at once: never a server error, and what was shown is what is saved", True,
               all(s in (200, 409) for s in got) and (got[0] != 200 or sql(f"SELECT status FROM students WHERE id = {only}") == "PASSED_OUT"), got)
        sql(f"UPDATE students SET status = 'ACTIVE' WHERE id = {only}")
        sql(f"UPDATE school_classes SET promotion_status = NULL WHERE id = {solo}")
    record(api(path(solo, "/request"), "PUT"), "boundary", "a next year without this class: repeating needs a class", 400, h.call("POST", path(solo, "/approve"), {"lastClass": True, "decisions": [x(only, "REPEAT")]})[0])
    answer = approve(h, "one student is placed in another class to repeat", 200, solo, {"lastClass": True, "decisions": [x(only, "REPEAT", n10)]})
    record(api(path(solo, "/approve"), "POST"), "consistency", "the numbers", (0, 1, 0, 0, 0, 0), numbers(answer))

    # Two classes into the same new class at the same moment, and a big class
    pair = [new_class(f"Pair {i}", None) for i in range(4)]
    for i, klass in enumerate(pair):
        for n in range(3):
            new_student(740 + 10 * i + n, klass)
    codes = [s for s, _ in parallel([lambda k=k: h.call("POST", path(k, "/approve"), {"nextClassId": n6b}) for k in pair])]
    record(api(path(pair[0], "/approve"), "POST"), "concurrent", "four classes into one new class", [200] * 4, codes)
    big = new_class("Big", None)
    numbers_1000 = "WITH RECURSIVE n AS (SELECT 1 AS i UNION ALL SELECT i + 1 FROM n WHERE i < 1000) SELECT "
    sql(f"INSERT INTO students (school_id, admission_number, admission_date, first_name, gender, date_of_birth, status, created_by, created_at, updated_at) {numbers_1000}{c.id}, CONCAT('BIG', i), '2026-04-01', 'Big', 'MALE', '2012-01-01', 'ACTIVE', 1, NOW(6), NOW(6) FROM n")
    sql(f"INSERT INTO student_academic_mapping (school_id, student_id, academic_year_id, class_id, roll_number, status, created_by, created_at, updated_at) SELECT {c.id}, id, {c.year}, {big}, SUBSTRING(admission_number, 4), 'ACTIVE', 1, NOW(6), NOW(6) FROM students WHERE school_id = {c.id} AND admission_number LIKE 'BIG%'")
    start = time.time()
    answer = approve(h, "1000 students at once", 200, big, {"nextClassId": n6a})
    took = time.time() - start
    print(f"  1000 students approved in {took * 1000:.0f} ms")
    record(api(path(big, "/approve"), "POST"), "consistency", "all of them moved, within 5 seconds", ((1000, 0, 0, 0, 0, 0), True), (numbers(answer), took < 5))
    counted = new_class("Counted", None)
    new_student(790, counted)
    count(boss, "PUT", path(counted, "/request"), {"nextClassId": n6a})
    at = see(h, counted)["requestedAt"]
    count(h, "POST", path(counted, "/approve"), {"requestedAt": at})

    # The year is switched. Class 5 B was sent but never approved.
    sql(f"CALL switch_academic_year({c.id}, '2027-2028')")
    go(boss, "security", "the class teacher and the old year", 403, "GET", path(b5))
    send(boss, "the class teacher and the old year", 403, b5, {"nextClassId": n6b})
    waiting = [s for s in go(h, "positive", "the old year", 200, "GET", f"{base}/requests?yearId={c.year}") if s["status"] == "REQUESTED"]
    record(api(base + "/requests"), "consistency", "the forgotten class is found", [(b5, 1, 0)], [(s["classId"], s["students"], s["alreadyInNewYear"]) for s in waiting])
    approve(h, "the forgotten class", 200, b5, {"requestedAt": waiting[0]["requestedAt"]})
    record(api(path(b5, "/approve"), "POST"), "consistency", "moved into the current year", [(str(n6b),)], row(f"SELECT class_id FROM student_academic_mapping WHERE student_id = {in_b} AND academic_year_id = {nxt}"))
    view = see(boss, n5a)
    record(api(path(n5a)), "consistency", "the new year starts without a request and without a next year", (None, None, None, False), (view["status"], view["nextYear"], view["exam"], view["canRequest"]))
    # Two years back is closed
    sql(f"CALL prepare_academic_year({c.id}, '2028-2029', '2028-29', '{TODAY.year + 2}-04-01', '{TODAY.year + 3}-03-31', NULL)")
    sql(f"CALL switch_academic_year({c.id}, '2028-2029')")
    more = new_student(799, class_id("Class 6", "A", int(sql(f"SELECT id FROM academic_years WHERE school_id = {c.id} AND status = 'CURRENT'"))), int(sql(f"SELECT id FROM academic_years WHERE school_id = {c.id} AND status = 'CURRENT'")))
    record("consistency", "consistency", "a student was added", True, bool(more))
    approve(h, "a year that is long over", 409, empty, {"nextClassId": n6a})
    record("all", "consistency", "no student has two classes in a year", "0", sql(f"SELECT COUNT(*) - COUNT(DISTINCT student_id, academic_year_id) FROM student_academic_mapping WHERE school_id = {c.id}"))


# --------------------------------------------------------------- the same moment
def races(root, a):
    print("\nParallel calls")
    h, n = a.head, 8
    def statuses(calls):
        return sorted(s for s, _ in parallel(calls))
    def one(api, name, answers, good):
        record(api, "concurrent", name + ": exactly one works, no 5xx", (1, 0),
               (answers.count(good), sum(s >= 500 for s in answers)), answers)
    def none5(api, name, answers, good=None):
        record(api, "concurrent", name + ": all answered properly", 0,
               sum(s >= 500 or (good is not None and s != good) for s in answers), answers)
    u = "/api/v1/users"
    one("POST /api/v1/users", "same username", statuses([lambda: h.call("POST", u, person("same." + TAG, "S", a.roles["Empty"]))] * n), 201)
    none5("POST /api/v1/users", "different users", statuses([lambda i=i: h.call("POST", u, person(f"many{i}.{TAG}", "S", a.roles["Empty"])) for i in range(n)]), 201)
    one("POST /api/v1/school-roles/school/{id}", "same role", statuses([lambda: h.call("POST", f"/api/v1/school-roles/school/{a.id}", {"roleName": "Race"})] * n), 201)
    none5("PUT /api/v1/school-roles/{id}/modules", "same role", statuses([lambda i=i: h.call("PUT", f"/api/v1/school-roles/{a.roles['Empty']}/modules", {"schoolModuleMappingIds": list(a.modules.values())[i:]}) for i in range(n)]), 200)
    record("PUT /api/v1/school-roles/{id}/modules", "consistency", "no duplicate rows", "0", sql(
        f"SELECT COUNT(*) - COUNT(DISTINCT school_module_mapping_id) FROM role_module_mapping WHERE role_id = {a.roles['Empty']}"))
    s = a.students_path
    one(f"POST {template(s)}", "same admission number", statuses([lambda i=i: h.call("POST", s, a.student(800 + i, admissionNumber="RACE")) for i in range(n)]), 201)
    one(f"POST {template(s)}", "same roll number", statuses([lambda i=i: h.call("POST", s, a.student(820 + i, academicMapping={"academicYearId": a.year, "classId": a.classes["A"], "rollNumber": "RR"})) for i in range(n)]), 201)
    none5(f"POST {template(s)}", "24 different students", statuses([lambda i=i: h.call("POST", s, a.student(840 + i)) for i in range(24)]), 201)
    none5(f"PUT {template(s)}/{{id}}", "same student", statuses([lambda i=i: h.call("PUT", f"{s}/{a.students[0]}", a.student(1, lastName=f"P{i}")) for i in range(n)]), 200)
    record(f"PUT {template(s)}/{{id}}", "consistency", "one active primary guardian", "1", sql(
        f"SELECT COUNT(*) FROM student_guardians WHERE student_id = {a.students[0]} AND status = 'ACTIVE' AND is_primary_contact"))
    c = a.academics + "/classes"
    one(f"POST {template(c)}", "same class", statuses([lambda: h.call("POST", c, a.class_body("RC"))] * n), 201)
    mixed, broken = [], 0
    for r in range(6):
        mixed += statuses([lambda i=i: h.call("POST", c, a.class_body("A" if i % 2 else None, className=f"Mixed {r}", classTeacherId=None)) for i in range(n)])
        broken += sql(f"SELECT COUNT(DISTINCT section_name IS NULL) FROM school_classes WHERE school_id = {a.id} AND class_name = 'Mixed {r}'") != "1"
    none5(f"POST {template(c)}", "with and without a section", mixed)
    record(f"POST {template(c)}", "concurrent", "never a row without a section next to sections", 0, broken)
    b = a.academics + "/subjects"
    one(f"POST {template(b)}", "same subject", statuses([lambda: h.call("POST", b, {"classIds": list(a.classes.values()), "subjectName": "Race", "subjectCode": "RACE"})] * n), 201)
    f = a.fees
    one("POST /api/v1/fees/school/{id}/types", "same fee type", statuses([lambda: h.call("POST", f + "/types", {"feeName": "Race", "chargeFrequency": "YEARLY"})] * n), 201)
    one("POST /api/v1/fees/school/{id}/structures", "same structure", statuses([lambda: h.call("POST", f + "/structures", a.structure("Race"))] * n), 201)
    none5("POST /api/v1/fees/school/{id}/structures", "different structures", statuses([lambda i=i: h.call("POST", f + "/structures", a.structure(f"Many{i}")) for i in range(n)]), 201)
    answers = parallel([lambda: h.call("POST", f + "/assignments", a.assign(a.students))] * n)
    none5("POST /api/v1/fees/school/{id}/assignments", "same students", [x[0] for x in answers], 200)
    record("POST /api/v1/fees/school/{id}/assignments", "consistency", "nobody is charged twice", "0", sql(
        f"SELECT COUNT(*) - COUNT(DISTINCT student_id, fee_type_id, charge_period) FROM student_fees WHERE school_id = {a.id}"))
    student = a.students[5]
    fee = next(x for x in a.account(student)["fees"] if x["paidAmount"] == 0)
    one("POST /api/v1/fees/school/{id}/payments", "the full amount", statuses([lambda: h.call("POST", f + "/payments", a.payment(student, fee["id"], fee["amount"]))] * n), 201)
    others = [(st, x) for st in a.students[3:5] for x in a.account(st)["fees"]]
    none5("POST /api/v1/fees/school/{id}/payments", "many students", statuses([lambda st=st, x=x: h.call("POST", f + "/payments", a.payment(st, x["id"], 1)) for st, x in others * 4]), 201)
    record("POST /api/v1/fees/school/{id}/payments", "consistency", "no receipt number twice or left out", "1", sql(
        f"SELECT MAX(receipt_number) = COUNT(DISTINCT receipt_number) FROM fee_payments WHERE school_id = {a.id}"))
    me = "/api/v1/hrms/me/leaves"
    one("POST /api/v1/hrms/me/leaves", "same dates", statuses([lambda: a.nobody.call("POST", me, a.leave_body(a.next_monday(20)))] * n), 201)
    leave = a.nobody.call("POST", me, a.leave_body(a.next_monday(27)))[1]["id"]
    d = f"/api/v1/hrms/leaves/{leave}"
    one("PATCH /api/v1/hrms/leaves/{id}/decision", "approve and reject", statuses(
        [lambda i=i: h.call("PATCH", d + "/decision", {"decision": "APPROVED" if i % 2 else "REJECTED", "note": "x"}) for i in range(n)]), 200)
    none5("PUT /api/v1/hrms/school/{id}/attendance", "same day", statuses([lambda i=i: h.call("PUT", a.hrms + "/attendance", {
        "date": str(a.work_day), "entries": [{"userId": x, "status": "PRESENT" if i % 2 else "ABSENT"} for x in (a.ids["nobody"], a.ids["office"], a.ids["head"])]}) for i in range(n)]), 200)
    # Two people become each other's supervisor at the same moment
    loops, broken = [], 0
    pair = [h.call("POST", u, person(f"loop{i}.{TAG}", "L", a.roles["Empty"]))[1]["id"] for i in range(2)]
    for _ in range(6):
        for x in pair:
            h.call("PUT", f"{u}/{x}", update_body(reportingManagerId=a.ids["head"]))
        loops += statuses([lambda x=x, y=y: h.call("PUT", f"{u}/{x}", update_body(reportingManagerId=y)) for x, y in (pair, pair[::-1])])
        broken += sql(f"SELECT COUNT(*) FROM users x JOIN users y ON y.id = x.reporting_manager_id AND y.reporting_manager_id = x.id WHERE x.id = {pair[0]}") != "0"
    record("PUT /api/v1/users/{id}", "concurrent", "two people cannot become each other's supervisor", 0, broken, loops)
    none5("PUT /api/v1/users/{id}", "supervisors crosswise", loops)


def main():
    if not os.environ.get("MYSQL_DATABASE"):
        sys.exit("Set MYSQL_DATABASE to the name of a separate test database first.")
    if LOG:
        sql(f"SET GLOBAL general_log_file = '{LOG}'; SET GLOBAL general_log = 'ON'")
    root = login(flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    print("\nTwo schools with everything")
    a, b = School(root, "a"), School(root, "b")
    a.reuse_detection = sql("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                            "AND table_name = 'refresh_tokens' AND column_name = 'rotated_at'") == "1"
    for s in (a, b):
        s.fee_id = s.account(s.students[0])["fees"][0]["id"]
        day = TODAY - timedelta(days=1)
        s.work_day = day - timedelta(days=1) if day.weekday() == 6 else day
    before = {t: sql(f"SELECT COALESCE(SUM(CRC32(CONCAT_WS('|', {c}))), 0) FROM {t} WHERE school_id = {b.id}") for t, c in (
        ("users", "id, first_name, status, reporting_manager_id"), ("students", "id, first_name, status"), ("school_roles", "id, role_name, status"),
        ("student_fees", "id, amount, paid_amount, status"), ("school_classes", "id, class_name, section_name, status"),
        ("subjects", "id, subject_name, status"), ("leave_requests", "id, status"), ("holidays", "id, holiday_date"), ("school_events", "id, heading, start_date, end_date"),
        ("timetable_periods", "id, period_name, start_time, end_time"), ("timetable_slots", "id, class_id, subject_id, day_of_week, period_id"),
        ("exams", "id, exam_name, status"), ("exam_classes", "exam_id, class_id, status"), ("exam_subjects", "id, theory_max_marks"),
        ("exam_marks", "exam_subject_id, student_id, theory_marks"), ("grade_ranges", "grade_name, min_percentage"))}
    access(root, a, b)
    for table, value in before.items():
        columns = {"users": "id, first_name, status, reporting_manager_id", "students": "id, first_name, status", "school_roles": "id, role_name, status",
                   "student_fees": "id, amount, paid_amount, status", "school_classes": "id, class_name, section_name, status",
                   "subjects": "id, subject_name, status", "leave_requests": "id, status", "holidays": "id, holiday_date",
                   "school_events": "id, heading, start_date, end_date", "timetable_periods": "id, period_name, start_time, end_time",
                   "timetable_slots": "id, class_id, subject_id, day_of_week, period_id", "exams": "id, exam_name, status",
                   "exam_classes": "exam_id, class_id, status", "exam_subjects": "id, theory_max_marks",
                   "exam_marks": "exam_subject_id, student_id, theory_marks", "grade_ranges": "grade_name, min_percentage"}[table]
        record("all APIs", "security", f"the attacks changed nothing in {table} of the other school", value,
               sql(f"SELECT COALESCE(SUM(CRC32(CONCAT_WS('|', {columns}))), 0) FROM {table} WHERE school_id = {b.id}"))
    escalation(root, a)
    attendance(root, a, b)
    calendar(root, a, b)
    timetable(root, a, b)
    exams(root, a, b)
    promotion(root, b)
    flows(root, a)
    values(root, a)
    races(root, a)
    tokens(root, a)
    go(root, "positive", "delete a school", 204, "DELETE", f"/api/v1/schools/{b.id}")
    go(root, "negative", "delete it twice", 404, "DELETE", f"/api/v1/schools/{b.id}")
    go(b.head, "security", "access token after the school was deleted", 401, "GET", "/api/v1/users/me")
    go(root, "security", "nothing can be added to a deleted school: class", (404, 409), "POST", b.academics + "/classes", b.class_body("DEL"))
    go(root, "security", "nothing can be added to a deleted school: student", 404, "POST", b.students_path, b.student(990))
    huge = {"username": "x" * 5_000_000, "password": "y"}
    fresh = Client()
    csrf = fresh.call("GET", "/api/auth/csrf")[1]
    try:
        answer = fresh.call("POST", "/api/auth/login", huge, {csrf["headerName"]: csrf["token"]})[0]
    except SystemExit:
        # The backend may close the connection before everything is sent
        answer = "connection closed"
    record("POST /api/auth/login", "security", "a very large body is refused", (400, "connection closed"), answer)
    if LOG:
        sql("SET GLOBAL general_log = 'OFF'")
    failed = [r for r in results if not r["passed"]]
    print(f"\n{len(results)} checks, {len(failed)} failed.")
    if len(sys.argv) > 1:
        with open(sys.argv[1], "w") as out:
            json.dump({"results": results, "counts": counts}, out, indent=1)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
