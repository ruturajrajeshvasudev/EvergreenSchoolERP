#!/usr/bin/env python3
"""End-to-end check of login tokens, teacher APIs, student attendance, calendar and
events, timetable, exams, and the promotion of a class.

Run after school_setup_flow.py and academic_flow.py: it uses their school (its principal
is the Super Admin) and their college. The school needs ATTENDANCE, TIMETABLE_MGMT and
EXAMINATION. The backend must be running, with db/migrations up to
017_class_promotion.sql.

  python3 e2e/new_modules_flow.py

It writes only in the test school and adds new teachers, classes, students and one exam
every time, so it can be run again and again, also on the normal database. It keeps the
school timings and grades that are there already. It needs no access to MySQL. A class is
only promoted if the next academic year is prepared; otherwise the refusal is checked.
Settings (environment variables): those of school_setup_flow.py.
"""
import json
import sys
import time
from datetime import date, timedelta

import school_setup_flow as flow
import student_flow as students
from academic_flow import STATE_FILE, api, get
from school_setup_flow import Client, check, person

PERIODS = [("PERIOD", "Period 1", "08:00", "08:45"), ("PERIOD", "Period 2", "08:45", "09:30"),
           ("BREAK", "Short break", "09:30", "09:45"), ("PERIOD", "Period 3", "09:45", "10:30")]
GRADES = [("A", 75), ("B", 50), ("C", 35), ("E", 0)]


def cookies(client):
    return next(h for h in client.http.handlers if hasattr(h, "cookiejar")).cookiejar


def refresh_cookie(client):
    return next((c.value for c in cookies(client) if c.name == "refresh_token"), None)


def refresh_with(client, token):
    """The status of a refresh with this token, from another browser"""
    csrf = client.call("GET", "/api/auth/csrf")[1]
    xsrf = next(c.value for c in cookies(client) if c.name == "XSRF-TOKEN")
    return Client().call("POST", "/api/auth/refresh", None, {
        csrf["headerName"]: csrf["token"], "Cookie": f"XSRF-TOKEN={xsrf}; refresh_token={token}"})[0]


def main():
    if not STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py and academic_flow.py first.")
    state = json.loads(STATE_FILE.read_text())
    school, college, tag = state["schoolId"], state["collegeId"], str(time.time_ns() // 1_000_000)
    root = Client().login("IT admin", flow.ROOT_USERNAME, flow.ROOT_PASSWORD)
    head = Client().login("Principal", f"principal.{state['tag']}", flow.TEST_PASSWORD)
    year = next(y["id"] for y in get(head, school, "/years") if y["status"] == "CURRENT")

    print("\n1. Teachers, classes, subjects and students")

    def staff(name):
        user = head.ok(f"{name.title()} is added", "POST", "/api/v1/users", {
            **person(f"{name}.{tag}", name.title(), 0), "roleIds": [], "staffType": "TEACHING"}, 201)
        return user["id"], Client().login(name.title(), f"{name}.{tag}", flow.TEST_PASSWORD)

    (meera_id, meera), (kiran_id, kiran) = staff("meera"), staff("kiran")
    name = f"New {tag}"
    for section in "AB":
        head.ok(f"Class {section}, without a class teacher", "POST", api(school, "/classes"), {
            "academicYearId": year, "className": name, "sectionName": section, "room": f"R{section} {tag}",
            "displayOrder": 92, "sectionCapacity": 40}, 201)

    def classes():
        return {c["sectionName"]: c for c in get(head, school, "/classes") if c["className"] == name}

    a, b = classes()["A"]["id"], classes()["B"]["id"]
    head.ok("Maths for A, without a teacher", "POST", api(school, "/subjects"), {
        "classIds": [a], "subjectName": "Maths", "subjectCode": "MAT"}, 201)
    head.ok("English for A", "POST", api(school, "/subjects"), {
        "classIds": [a], "subjectName": "English", "subjectCode": "ENG", "teacherId": meera_id}, 201)
    head.ok("Physics for B", "POST", api(school, "/subjects"), {
        "classIds": [b], "subjectName": "Physics", "subjectCode": "PHY", "teacherId": kiran_id}, 201)
    subjects = {s["subjectName"]: s["id"] for s in get(head, school, "/subjects") if s["classId"] in (a, b)}
    pupils = [head.ok(f"{first} is registered in A", "POST", students.path(school), students.student(
        f"NM-{tag}-{n}", first, {"academicYearId": year, "classId": a, "rollNumber": str(n)}), 201)["id"]
        for n, first in enumerate(("Isha", "Jay", "Kavya"), 1)]

    print("\n2. The three teacher APIs")
    class_teacher, subject_teacher = api(school, f"/classes/{a}/class-teacher"), api(school, f"/subjects/{subjects['Maths']}/teacher")
    head.ok("Meera becomes class teacher of A", "PATCH", class_teacher, {"teacherId": meera_id})
    head.ok("Kiran gets Maths", "PATCH", subject_teacher, {"teacherId": kiran_id})
    check("The class has Meera", classes()["A"]["classTeacher"]["id"], meera_id)
    check("Kiran's subjects are listed", sorted(s["subjectName"] for s in get(head, school, f"/subjects/teachers/{kiran_id}")),
          ["Maths", "Physics"])
    head.ok("A teacher who does not exist", "PATCH", class_teacher, {"teacherId": 999_999_999}, 404)
    head.ok("No teacher", "PATCH", subject_teacher, {}, 400)
    kiran.ok("Kiran may not select a class teacher", "PATCH", class_teacher, {"teacherId": kiran_id}, 403)
    head.ok("The principal may not use the college", "GET", api(college, f"/subjects/teachers/{kiran_id}"), status=403)

    print("\n3. My profile")
    me = meera.ok("Meera opens her profile", "GET", "/api/v1/users/me")
    check("It shows the three modules and her class",
          [me["attendanceEnabled"], me["timetableEnabled"], me["examinationEnabled"], me["classTeacher"],
           [c["classId"] for c in me["classTeacherOf"]]], [True, True, True, True, [a]])
    check("Kiran is no class teacher", kiran.ok("Kiran opens the profile", "GET", "/api/v1/users/me")["classTeacher"], False)

    print("\n4. Student attendance")
    register = f"/api/v1/attendance/classes/{a}"
    today = meera.ok("Meera sees her students", "GET", f"{register}/students")
    check("All three, nobody marked", [(s["studentId"], s["status"]) for s in today["students"]], [(p, None) for p in pupils])

    def mark(who, client, present, absent, status=200, day=today["date"]):
        return client.ok(who, "PUT", register, {"date": day, "presentStudentIds": present, "absentStudentIds": absent}, status)

    if today["dayOff"]:
        mark(f"Today is a day off ({today['dayOff']}), so it is refused", meera, pupils, [], 409)
    else:
        answer = mark("Meera submits, one is absent", meera, pupils[:2], pupils[2:])
        check("Two present, one absent", (answer["presentCount"], answer["absentCount"]), (2, 1))
        mark("Meera corrects it", meera, pupils[1:], pupils[:1])
        check("The correction is saved", [s["status"] for s in meera.call("GET", f"{register}/students")[1]["students"]],
              ["ABSENT", "PRESENT", "PRESENT"])
        mark("One student is missing", meera, pupils[:2], [], 409)
        mark("A student in both lists", meera, pupils, pupils[:1], 400)
    mark("A future date", meera, pupils, [], 400, str(date.today() + timedelta(days=3)))
    for who, client in (("Kiran", kiran), ("The principal", head), ("The IT admin", root)):
        mark(f"{who} is not the class teacher", client, pupils, [], 403)

    print("\n5. Calendar and events")
    calendar = f"/api/v1/calendar/school/{school}"
    start = date.today() + timedelta(days=5)
    event = {"heading": f"Annual day {tag}", "description": "Main hall", "startDate": str(start), "endDate": str(start + timedelta(days=1))}
    event_id = head.ok("The principal adds an event", "POST", calendar + "/events", event, 201)["id"]

    def shown(path):
        return [(e["startDate"], e["endDate"]) for e in kiran.ok("Kiran reads the calendar", "GET", calendar + path) if e["eventId"] == event_id]

    period = f"?from={start}&to={start + timedelta(days=3)}"
    check("The event is there", shown(period), [(event["startDate"], event["endDate"])])
    check("It is also upcoming", len(shown("/upcoming?limit=50")), 1)
    head.ok("The same event again", "POST", calendar + "/events", event, 409)
    head.ok("End before start", "POST", calendar + "/events", {**event, "endDate": str(date.today())}, 400)
    kiran.ok("Kiran may not add one", "POST", calendar + "/events", event, 403)
    head.ok("The principal may not read the college", "GET", f"/api/v1/calendar/school/{college}", status=403)
    head.ok("It becomes one day", "PUT", f"{calendar}/events/{event_id}", {"heading": event["heading"], "startDate": str(start)})
    check("The change is there", shown(period), [(str(start), str(start))])
    head.ok("The event is deleted", "DELETE", f"{calendar}/events/{event_id}", status=204)
    check("It is gone", shown(period), [])

    print("\n6. Timetable")
    base = f"/api/v1/timetable/school/{school}"
    if head.call("GET", base + "/timings")[0] == 404:
        head.ok("The principal sets the school day", "POST", base + "/timings", {
            "startTime": "08:00", "endTime": "14:00",
            "periods": [dict(zip(("type", "name", "startTime", "endTime"), p)) for p in PERIODS]}, 201)
    timings = kiran.ok("Everybody reads the school day", "GET", base + "/timings")
    first, second = [p["id"] for p in timings["periods"] if p["type"] == "PERIOD"][:2]
    pause = next(p["id"] for p in timings["periods"] if p["type"] == "BREAK")
    head.ok("The school day cannot be created twice", "POST", base + "/timings", {
        "startTime": "08:00", "endTime": "14:00", "periods": [dict(zip(("type", "name", "startTime", "endTime"), PERIODS[0]))]}, 409)
    slots = lambda class_id: f"{base}/classes/{class_id}/slots"
    lesson = lambda subject, period_id, day="MONDAY", **more: {"subjectId": subjects[subject], "day": day, "periodId": period_id, **more}
    meera.ok("Meera fills her class", "POST", slots(a), {"slots": [lesson("Maths", first), lesson("English", second)]}, 201)
    week = kiran.ok("Everybody reads the week", "GET", f"{base}/classes/{a}")
    check("Two lessons, in the room of the class", [(s["subjectName"], s["room"]) for s in week["slots"]],
          [("Maths", f"RA {tag}"), ("English", f"RA {tag}")])
    check("Kiran cannot edit it", week["canEdit"], False)
    kiran.ok("Kiran may not add a lesson", "POST", slots(a), {"slots": [lesson("Maths", first, "TUESDAY")]}, 403)
    clash = head.ok("Kiran cannot teach two classes at once", "POST", slots(b), {"slots": [lesson("Physics", first)]}, 409)
    check("The message names the clash", "clash" in clash["message"], True)
    head.ok("A room is used once", "POST", slots(b), {"slots": [lesson("Physics", second, room=f"RA {tag}")]}, 409)
    head.ok("No lesson in the break", "POST", slots(b), {"slots": [lesson("Physics", pause)]}, 400)
    head.ok("Another period is free", "POST", slots(b), {"slots": [lesson("Physics", second)]}, 201)
    check("Kiran's own week has both classes", sorted(s["subjectName"] for s in kiran.call(
        "GET", f"{base}/teachers/{kiran_id}")[1]["slots"]), ["Maths", "Physics"])
    english = next(s["id"] for s in week["slots"] if s["subjectName"] == "English")
    meera.ok("English moves to Tuesday", "PUT", f"{slots(a)}/{english}", lesson("English", second, "TUESDAY"))
    meera.ok("English is removed", "DELETE", f"{slots(a)}/{english}", status=204)
    check("Only Maths is left", [s["subjectName"] for s in head.call("GET", f"{base}/classes/{a}")[1]["slots"]], ["Maths"])

    print("\n7. Exams, marks and report cards")
    exams = f"/api/v1/exams/school/{school}"
    if not head.ok("The grades", "GET", exams + "/grades")["grades"]:
        head.ok("The principal sets the grades", "PUT", exams + "/grades", {
            "grades": [{"grade": g, "minPercentage": m} for g, m in GRADES]})
    grades = head.call("GET", exams + "/grades")[1]["grades"]
    grade = lambda percent: max((g for g in grades if g["minPercentage"] <= percent), key=lambda g: g["minPercentage"])["grade"]
    body = {"examName": f"Exam {tag}", "startDate": str(date.today()), "endDate": str(date.today()), "classIds": [a]}
    exam_id = head.ok("The principal creates an exam", "POST", exams, body, 201)["id"]
    exam = f"{exams}/{exam_id}"
    klass = f"{exam}/classes/{a}"
    visible = lambda client: exam_id in [e["id"] for e in client.call("GET", exams)[1]]
    head.ok("The same name again", "POST", exams, body, 409)
    kiran.ok("Kiran may not create one", "POST", exams, {**body, "examName": "X"}, 403)
    check("Teachers do not see a draft", visible(meera), False)
    head.ok("The exam is opened", "POST", exam + "/open")
    check("Now they do", visible(meera), True)
    parts = {"subjects": [
        {"subjectId": subjects["Maths"], "theoryMaxMarks": 80, "theoryPassingMarks": 28, "practicalMaxMarks": 20, "practicalPassingMarks": 7},
        {"subjectId": subjects["English"], "theoryMaxMarks": 100, "theoryPassingMarks": 35}]}
    kiran.ok("Kiran may not set the maximum marks", "PUT", klass + "/subjects", parts, 403)
    meera.ok("Meera sets them", "PUT", klass + "/subjects", parts)
    maths, english = (f"{klass}/subjects/{subjects[s]}/marks" for s in ("Maths", "English"))
    kiran.ok("More than the maximum is refused", "PUT", maths, {"marks": [{"studentId": pupils[0], "theory": 80.5, "practical": 1}]}, 400)
    kiran.ok("Kiran may not enter English", "PUT", english, {"marks": [{"studentId": pupils[0], "theory": 1}]}, 403)
    saved = kiran.ok("Kiran enters Maths", "PUT", maths, {"marks": [
        {"studentId": pupils[0], "theory": 70.5, "practical": 18}, {"studentId": pupils[1], "theory": 60, "practical": 5},
        {"studentId": pupils[2], "theoryAbsent": True, "practical": 15}]})
    check("All three have marks", (saved["students"], saved["entered"]), (3, 3))
    missing = meera.ok("Locking too early is refused", "POST", klass + "/lock", status=409)
    check("The message names English", "English" in missing["message"], True)
    meera.ok("No report card before the lock", "GET", klass + "/results", status=409)
    meera.ok("Meera enters English", "PUT", english, {"marks": [
        {"studentId": pupils[0], "theory": 81.5}, {"studentId": pupils[1], "theory": 90}, {"studentId": pupils[2], "notApplicable": True}]})
    kiran.ok("Kiran may not lock", "POST", klass + "/lock", status=403)
    meera.ok("Meera locks the class", "POST", klass + "/lock")
    results = meera.ok("The report cards", "GET", klass + "/results")
    check("Totals, percentages, grades and results",
          [(s["studentId"], s["totalMarks"], s["totalMaxMarks"], s["percentage"], s["grade"], s["result"]) for s in results["students"]],
          [(pupils[0], 170, 200, 85, grade(85), "PASS"),       # 88.5 + 81.5
           (pupils[1], 155, 200, 77.5, grade(77.5), "FAIL"),   # practical of Maths below 7
           (pupils[2], 15, 100, 15, grade(15), "FAIL")])       # absent in theory, no English
    card = meera.ok("One report card", "GET", f"{exam}/students/{pupils[0]}/report-card")
    check("It is the same", card["student"], results["students"][0])
    kiran.ok("Kiran may not see all report cards", "GET", klass + "/results", status=403)
    kiran.ok("Locked marks cannot change", "PUT", maths, {"marks": [{"studentId": pupils[0], "theory": 1, "practical": 1}]}, 409)
    meera.ok("Meera may not open it again", "POST", klass + "/reopen", status=403)
    head.ok("The principal opens it again", "POST", klass + "/reopen")
    meera.ok("The report cards are hidden", "GET", klass + "/results", status=409)
    meera.ok("Meera locks it again", "POST", klass + "/lock")
    head.ok("An exam with marks cannot be deleted", "DELETE", exam, status=409)
    head.ok("The principal may not see the college", "GET", f"/api/v1/exams/school/{college}", status=403)

    print("\n8. Promotion")
    promotions = f"/api/v1/promotions/school/{school}"
    promote = f"{promotions}/classes/{a}"
    sheet = meera.ok("Meera opens the promotion of her class", "GET", promote)
    check("Who failed has no decision", [(s["studentId"], s["examResult"], s["decision"]) for s in sheet["students"]],
          [(pupils[0], "PASS", "PROMOTE"), (pupils[1], "FAIL", None), (pupils[2], "FAIL", None)])
    kiran.ok("Kiran may not open it", "GET", promote, status=403)
    kiran.ok("Kiran may not see all classes", "GET", promotions + "/requests", status=403)
    check("The principal sees the class, nothing sent", [c["status"] for c in head.ok(
        "The principal opens the list", "GET", promotions + "/requests") if c["classId"] == a], [None])
    meera.ok("Meera may not approve", "POST", promote + "/approve", {"lastClass": True}, 403)
    if sheet["nextYear"] is None:
        meera.ok("The next year is not prepared, so it is refused", "PUT", promote + "/request", {"lastClass": True}, 409)
    else:
        answer = meera.ok("Meera sends the class: it is the last one", "PUT", promote + "/request", {"lastClass": True})
        check("One passes out, two are open", (answer["passedOut"], answer["withoutDecision"]), (1, 2))
        head.ok("The principal sends it back", "POST", promote + "/return", {"reason": "Please check again"})
        check("Meera sees the reason", meera.call("GET", promote)[1]["note"], "Please check again")
        meera.ok("Meera sends it again", "PUT", promote + "/request", {"lastClass": True})
        sent = {"requestedAt": head.call("GET", promote)[1]["requestedAt"]}
        head.ok("Two students still need a decision", "POST", promote + "/approve", sent, 409)
        target = sheet["nextClasses"][0]["classId"]
        repeat = [{"studentId": p, "decision": "REPEAT", "nextClassId": target} for p in pupils[1:]]
        head.ok("The principal decides and approves", "POST", promote + "/approve", {**sent, "decisions": repeat})
        head.ok("Approving twice is refused", "POST", promote + "/approve", sent, 409)
        check("The students have moved", [s["newClassId"] for s in head.call("GET", promote)[1]["students"]], [None, target, target])
    head.ok("The principal may not see the college", "GET", f"/api/v1/promotions/school/{college}/requests", status=403)

    print("\n9. Login tokens")
    old = refresh_cookie(kiran)
    csrf = kiran.call("GET", "/api/auth/csrf")[1]
    kiran.ok("Refresh without a CSRF token", "POST", "/api/auth/refresh", status=403)
    status, answer = kiran.call("POST", "/api/auth/refresh", None, {csrf["headerName"]: csrf["token"]})
    check("Kiran gets a new access token", status, 200)
    kiran.token = answer["accessToken"]
    check("The login token was replaced", refresh_cookie(kiran) not in (None, old), True)
    check("The old one is refused", refresh_with(kiran, old), 401)
    kiran.ok("Kiran is still logged in", "GET", "/api/v1/users/me")
    last = refresh_cookie(kiran)
    head.ok("Kiran is blocked", "PATCH", f"/api/v1/users/{kiran_id}/block")
    kiran.ok("The access token stops at once", "GET", "/api/v1/users/me", status=401)
    check("The login token too", refresh_with(kiran, last), 401)
    meera.ok("Meera logs out everywhere", "POST", "/api/auth/logout-all", status=204)
    meera.ok("Her access token stops at once", "GET", "/api/v1/users/me", status=401)
    for who, method, target in (("students", "GET", students.path(school)), ("attendance", "GET", register + "/students"),
                                ("calendar", "GET", calendar), ("timetable", "GET", base + "/timings"), ("exams", "GET", exams), ("promotion", "GET", promote)):
        Client().ok(f"Without a login: {who}", method, target, status=401)

    print(f"\nAll {flow.passed} checks passed.")


if __name__ == "__main__":
    main()
