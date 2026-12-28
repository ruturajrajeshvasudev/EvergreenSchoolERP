#!/usr/bin/env python3
"""End-to-end check of staff leave and attendance (HRMS).

Run after school_setup_flow.py and academic_flow.py: it uses their school (principal,
teacher and accountant, who both report to the principal) and their college, which
stays without HRMS. The backend must be running, with db/migrations up to 006_hrms.sql.

  python3 e2e/hrms_flow.py start      Checks everything is closed before the purchase,
                                      then prints the INSERT for the school.
  (run that INSERT in MySQL yourself: there is no API for it on purpose)
  python3 e2e/hrms_flow.py continue   Everything after that.

To repeat it, run the other two again first, for a new school and college.
Settings (environment variables): those of school_setup_flow.py.
"""
import json
import sys
from datetime import date, timedelta

import school_setup_flow as flow
from academic_flow import STATE_FILE
from school_setup_flow import Client, check, create_role, person

SUNDAY = 6


def load_state():
    if not STATE_FILE.exists():
        sys.exit("Run school_setup_flow.py and academic_flow.py first.")
    return json.loads(STATE_FILE.read_text())


def login(who, username):
    return Client().login(who, username, flow.TEST_PASSWORD)


def school(school_id, path):
    return f"/api/v1/hrms/school/{school_id}{path}"


def check_menu(client, who, hrms_enabled, manager, hr):
    profile = client.ok(f"{who} opens my profile", "GET", "/api/v1/users/me")
    check(f"{who}: hrmsEnabled {hrms_enabled}, manager {manager}, HR {hr}",
          (profile["hrmsEnabled"], profile["manager"],
           "HRMS" in flow.module_keys(profile["modules"])), (hrms_enabled, manager, hr))
    return profile["id"]


def check_closed(client, who, school_id):
    today = date.today().isoformat()
    calls = [("GET", "/api/v1/hrms/me/leave-balance", None),
             ("GET", "/api/v1/hrms/me/leaves", None),
             ("GET", "/api/v1/hrms/me/attendance", None),
             ("POST", "/api/v1/hrms/me/leaves",
              {"leaveTypeId": 1, "startDate": today, "endDate": today, "reason": "Test"}),
             ("GET", "/api/v1/hrms/approvals", None),
             ("GET", school(school_id, "/leaves"), None)]
    check(f"All leave and attendance calls refuse the {who}",
          [client.call(*call)[0] for call in calls], [403] * len(calls))


def apply(client, who, type_id, start, end, expected_status, expected_days, half_day=False):
    leave = client.ok(f"{who} applies for leave", "POST", "/api/v1/hrms/me/leaves", {
        "leaveTypeId": type_id, "startDate": start.isoformat(), "endDate": end.isoformat(),
        "halfDay": half_day, "reason": "E2E test"}, 201)
    check(f"  It counts {expected_days} days and is {expected_status}",
          (leave["days"], leave["status"]), (expected_days, expected_status))
    return leave["id"]


def decide(client, name, leave_id, decision, expected, note=None):
    """expected is the new status of the leave, or the error code"""
    status, answer = client.call("PATCH", f"/api/v1/hrms/leaves/{leave_id}/decision",
                                 {"decision": decision, "note": note})
    check(name, answer["status"] if status == 200 else status, expected)


def waiting(client):
    _, page = client.call("GET", "/api/v1/hrms/approvals")
    return sorted(leave["id"] for leave in page["content"])


def balance(client, type_id):
    _, answer = client.call("GET", "/api/v1/hrms/me/leave-balance")
    row = next(row for row in answer["balances"] if row["leaveTypeId"] == type_id)
    return row["approvedDays"], row["pendingDays"], row["availableDays"]


def start():
    state = load_state()
    print("\n1. Before HRMS is purchased")
    for who, username, manager in (("Teacher", f"teacher.{state['tag']}", False),
                                   ("Principal", f"principal.{state['tag']}", True)):
        client = login(who, username)
        check_menu(client, who, False, manager, False)
        check_closed(client, who.lower(), state["schoolId"])
    print(f"""
{flow.passed} checks passed. Now run this in MySQL, then run this script with "continue":

INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT s.id, m.id, 'ACTIVE'
FROM schools s
INNER JOIN modules m
    ON m.module_key = 'HRMS'
WHERE s.id = {state['schoolId']};
""")


def test_leave(principal, teacher, accountant, hr, types):
    casual, maternity = types
    thursday = date.today() + timedelta(days=7)
    while thursday.weekday() != 3:
        thursday += timedelta(days=1)
    if thursday.month == 3 and thursday.day > 27:  # a leave cannot cross into the next leave year
        thursday += timedelta(days=7)
    friday, monday = thursday + timedelta(days=1), thursday + timedelta(days=4)
    hr["client"].ok("HR adds a holiday on the Friday", "POST", school(hr["school"], "/holidays"),
                    {"holidayName": "Test holiday", "startDate": friday.isoformat()}, 201)

    print("\n4. Casual leave: the reporting manager decides")
    leave = apply(teacher, "Teacher", casual, thursday, monday, "PENDING_MANAGER", 3)
    teacher.ok("A second request for the same dates is rejected", "POST",
               "/api/v1/hrms/me/leaves", {
                   "leaveTypeId": casual, "startDate": thursday.isoformat(),
                   "endDate": thursday.isoformat(), "reason": "E2E test"}, 409)
    check("The principal sees the request", waiting(principal), [leave])
    check("The accountant sees no requests", waiting(accountant), [])
    decide(accountant, "The accountant cannot decide it", leave, "APPROVED", 404)
    decide(teacher, "The teacher cannot decide their own leave", leave, "APPROVED", 403)
    decide(hr["client"], "HR cannot skip the reporting manager", leave, "APPROVED", 403)
    decide(principal, "The principal approves it", leave, "APPROVED", "APPROVED")
    check("The teacher has 3 of 12 casual days used, 9 left", balance(teacher, casual), (3, 0, 9))

    leave = apply(accountant, "Accountant", casual, thursday, thursday, "PENDING_MANAGER", 0.5, True)
    decide(principal, "A rejection needs a note", leave, "REJECTED", 400)
    decide(principal, "The principal rejects it with a note", leave, "REJECTED", "REJECTED", "Exams")
    check("The accountant still has all 12 days", balance(accountant, casual), (0, 0, 12))

    tuesday = monday + timedelta(days=1)
    leave = apply(teacher, "Teacher", casual, tuesday, tuesday, "PENDING_MANAGER", 1)
    teacher.ok("The teacher cancels it", "PATCH", f"/api/v1/hrms/leaves/{leave}/cancel")
    check("The cancelled day is free again", balance(teacher, casual), (3, 0, 9))

    print("\n5. Maternity leave: the manager, then HR")
    begin = monday + timedelta(days=14)
    leave = apply(teacher, "Teacher", maternity, begin, begin + timedelta(days=181),
                  "PENDING_MANAGER", 182)
    decide(principal, "The principal approves, and it goes to HR", leave, "APPROVED", "PENDING_HR")
    decide(principal, "The principal cannot approve in place of HR", leave, "APPROVED", 403)
    check("HR sees the request", waiting(hr["client"]), [leave])
    decide(hr["client"], "HR approves it", leave, "APPROVED", "APPROVED")

    print("\n6. Without a manager: straight to HR")
    leave = apply(principal, "Principal", casual, monday, monday, "PENDING_HR", 1)
    decide(principal, "The principal cannot decide their own leave", leave, "APPROVED", 403)
    decide(hr["client"], "HR approves it", leave, "APPROVED", "APPROVED")


def test_attendance(school_id, hr, people):
    print("\n7. Attendance")
    today = date.today()
    sunday = today - timedelta(days=(today.weekday() - SUNDAY) % 7)
    day = today - timedelta(days=1) if today.weekday() == SUNDAY else today
    path = school(school_id, "/attendance")
    ids = {who: person_id for who, (_, person_id) in people.items()}

    def entries(**marks):
        return [{"userId": ids[who], "status": mark} for who, mark in marks.items()]

    teacher = people["Teacher"][0]
    teacher.ok("The teacher cannot mark attendance", "PUT", path,
               {"date": day.isoformat(), "entries": entries(Teacher="PRESENT")}, 403)
    hr.ok("HR cannot mark a future date", "PUT", path,
          {"date": (today + timedelta(days=1)).isoformat(), "entries": entries(Teacher="PRESENT")}, 400)
    hr.ok("HR cannot mark a Sunday", "PUT", path,
          {"date": sunday.isoformat(), "entries": entries(Teacher="PRESENT")}, 409)
    hr.ok(f"HR marks {day}", "PUT", path, {"date": day.isoformat(), "entries": entries(
        Teacher="PRESENT", Accountant="ABSENT", Principal="HALF_DAY")})
    hr.ok("HR corrects the accountant to present", "PUT", path,
          {"date": day.isoformat(), "entries": entries(Accountant="PRESENT")})
    for who, expected in (("Teacher", "PRESENT"), ("Accountant", "PRESENT"), ("Principal", "HALF_DAY")):
        month = people[who][0].ok(f"{who} opens my attendance", "GET",
                                  f"/api/v1/hrms/me/attendance?month={day:%Y-%m}")
        check(f"  It shows {expected}", next(row["status"] for row in month["days"]
                                            if row["date"] == day.isoformat()), expected)
    report = hr.ok("HR opens the monthly report", "GET",
                   school(school_id, f"/attendance/report?month={day:%Y-%m}&size=100"))
    present = {row["userId"]: row["presentDays"] for row in find_rows(report)}
    check("The report has 1, 1 and 0.5 days present",
          [present[ids[who]] for who in ("Teacher", "Accountant", "Principal")], [1, 1, 0.5])


def find_rows(page):
    """The report puts the totals in the row or in a field 'totals' of the row"""
    return [{**row, **(row.get("totals") or {})} for row in page["content"]]


def resume():
    state = load_state()
    tag, school_id, college_id = state["tag"], state["schoolId"], state["collegeId"]

    print("\n2. The principal creates HR")
    principal = login("Principal", f"principal.{tag}")
    principal_id = check_menu(principal, "Principal", True, True, False)
    modules = principal.ok("Principal reads the purchased modules", "GET",
                           f"/api/v1/school-modules/{school_id}")
    hrms = next(module["id"] for module in modules if module["moduleKey"] == "HRMS")
    hr_role = create_role(principal, "Principal", school_id, "HR")
    principal.ok("Principal gives HR the HRMS module", "PUT",
                 f"/api/v1/school-roles/{hr_role}/modules", {"schoolModuleMappingIds": [hrms]})
    principal.ok("Principal creates the HR user", "POST", "/api/v1/users",
                 person(f"hr.{tag}", "HR", hr_role), 201)

    hr, teacher, accountant = (login(who, f"{name}.{tag}") for who, name in (
        ("HR", "hr"), ("Teacher", "teacher"), ("Accountant", "accountant")))
    check_menu(hr, "HR", True, False, True)
    teacher_id = check_menu(teacher, "Teacher", True, False, False)
    accountant_id = check_menu(accountant, "Accountant", True, False, False)

    print("\n3. HR sets up leave")
    for name, days, special in (("Casual", 12, False), ("Maternity", 182, True)):
        hr.ok(f"HR adds {name} leave", "POST", school(school_id, "/leave-types"), {
            "typeName": name, "daysPerYear": days, "needsHrApproval": special,
            "longLeave": special, "paid": True}, 201)
    teacher.ok("The teacher cannot add a leave type", "POST", school(school_id, "/leave-types"), {
        "typeName": "Extra", "needsHrApproval": False, "longLeave": False, "paid": True}, 403)
    ids = {row["leaveType"]: row["leaveTypeId"] for row in teacher.ok(
        "Teacher opens my leave balance", "GET", "/api/v1/hrms/me/leave-balance")["balances"]}
    check("The teacher can choose Casual and Maternity", sorted(ids), ["Casual", "Maternity"])

    test_leave(principal, teacher, accountant, {"client": hr, "school": school_id},
               (ids["Casual"], ids["Maternity"]))
    test_attendance(school_id, hr, {
        "Teacher": (teacher, teacher_id), "Accountant": (accountant, accountant_id),
        "Principal": (principal, principal_id)})

    print("\n8. The college without HRMS stays closed")
    director = login("Director", f"director.{state['collegeTag']}")
    check_menu(director, "Director", False, False, False)
    check_closed(director, "director", college_id)
    hr.ok("HR cannot open the leaves of the college", "GET",
          school(college_id, "/leaves"), status=403)

    print(f"""
All {flow.passed} checks passed.
Test users: principal.{tag}, teacher.{tag}, accountant.{tag}, hr.{tag}
(password: TEST_PASSWORD in school_setup_flow.py)
""")


if __name__ == "__main__":
    steps = {"start": start, "continue": resume}
    if len(sys.argv) != 2 or sys.argv[1] not in steps:
        sys.exit(__doc__)
    steps[sys.argv[1]]()
