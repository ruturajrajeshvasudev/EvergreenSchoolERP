#!/usr/bin/env python3
"""End-to-end check of the school setup flow, through the real APIs.

The backend must be running. Needs only Python 3.

  python3 e2e/school_setup_flow.py start      IT admin registers a school and its
                                              Super Admin role, then the INSERT for the
                                              purchased modules is printed.
  (run that INSERT in MySQL yourself: there is no API for it on purpose)
  python3 e2e/school_setup_flow.py continue   Everything after that.

Settings (environment variables): BASE_URL, ROOT_USERNAME, ROOT_PASSWORD.
Every "start" makes a new test school, so it can be run again and again.
"""
import http.cookiejar
import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import date, timedelta
from pathlib import Path

BASE_URL = os.environ.get("BASE_URL", "http://localhost:8080").rstrip("/")
ROOT_USERNAME = os.environ.get("ROOT_USERNAME", "root")
ROOT_PASSWORD = os.environ.get("ROOT_PASSWORD", "root")

# Only for the test users this script creates
TEST_PASSWORD = "Password@12345"

PURCHASED = ["ROLE_MANAGEMENT", "USER_MANAGEMENT", "STUDENT_MGMT", "FEE_MGMT"]
TEACHER_MODULES = ["STUDENT_MGMT"]
ACCOUNTANT_MODULES = ["FEE_MGMT", "STUDENT_MGMT"]

STATE_FILE = Path(__file__).resolve().parent.parent / "target" / "e2e-state.json"

passed = 0


def check(name, actual, expected):
    global passed
    if actual != expected:
        sys.exit(f"  FAIL  {name}\n        expected: {expected}\n        actual:   {actual}")
    passed += 1
    print(f"  PASS  {name}")


class Client:
    """One person using the API. Keeps their cookies and access token."""

    def __init__(self):
        self.http = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.token = None

    def call(self, method, path, body=None, headers=None):
        request = urllib.request.Request(
            BASE_URL + path, method=method,
            data=None if body is None else json.dumps(body).encode(),
            headers={"Content-Type": "application/json", **(headers or {})})
        if self.token:
            request.add_header("Authorization", f"Bearer {self.token}")
        try:
            with self.http.open(request, timeout=30) as response:
                status, text = response.status, response.read().decode()
        except urllib.error.HTTPError as error:
            wait = int(error.headers.get("Retry-After") or 0)
            if error.code == 429 and 0 < wait <= 60:
                # One user may send 100 requests a minute, and a long flow sends more
                print(f"        (rate limit reached, waiting {wait} seconds)")
                time.sleep(wait)
                return self.call(method, path, body, headers)
            status, text = error.code, error.read().decode()
        except urllib.error.URLError as error:
            sys.exit(f"  FAIL  Cannot reach {BASE_URL}: {error.reason}")
        try:
            return status, json.loads(text) if text else None
        except json.JSONDecodeError:
            return status, text

    def ok(self, name, method, path, body=None, status=200):
        actual, answer = self.call(method, path, body)
        if actual != status:
            print(f"        {method} {path} answered: {answer}")
        check(name, actual, status)
        return answer

    def login(self, who, username, password):
        _, csrf = self.call("GET", "/api/auth/csrf")
        status, answer = self.call(
            "POST", "/api/auth/login",
            {"username": username, "password": password},
            {csrf["headerName"]: csrf["token"]})
        check(f"{who} logs in", status, 200)
        self.token = answer["accessToken"]
        return self


def module_keys(answer):
    return sorted(module["moduleKey"] for module in answer)


def role_id(client, school_id, role_name):
    _, roles = client.call("GET", f"/api/v1/school-roles/school/{school_id}")
    return next(role["id"] for role in roles if role["roleName"] == role_name)


def create_role(client, who, school_id, role_name):
    client.ok(f"{who} creates the {role_name} role", "POST",
              f"/api/v1/school-roles/school/{school_id}", {"roleName": role_name}, 201)
    return role_id(client, school_id, role_name)


def person(username, first_name, role, **extra):
    return {"firstName": first_name, "lastName": "Test", "username": username,
            "password": TEST_PASSWORD, "gender": "OTHER", "mobile": "9876543210",
            "roleIds": [role], **extra}


def check_profile(client, who, role_name, school_id, expected, supervisor_id):
    profile = client.ok(f"{who} opens my profile", "GET", "/api/v1/users/me")
    check(f"{who} belongs to the new school", profile["schoolId"], school_id)
    check(f"{who} has only the {role_name} role",
          [role["roleName"] for role in profile["roles"]], [role_name])
    check(f"{who} sees exactly {', '.join(sorted(expected))}",
          module_keys(profile["modules"]), sorted(expected))
    check(f"{who} has the right supervisor",
          (profile["supervisor"] or {}).get("id"), supervisor_id)


def start():
    print("\n1. IT admin sets up the school")
    root = Client().login("IT admin", ROOT_USERNAME, ROOT_PASSWORD)
    tag = str(int(time.time()))
    today = date.today()
    school = root.ok("IT admin registers a school", "POST", "/api/v1/schools", {
        "schoolName": f"E2E Test School {tag}", "addressLine1": "1 Test Road",
        "city": "Pune", "state": "Maharashtra", "country": "India", "pincode": "411001",
        "contactPerson": "Test Principal", "contactNumber": "9876543210",
        "email": f"e2e.{tag}@example.com", "board": "CBSE", "schoolPackage": "STANDARD",
        "activationStartDate": today.isoformat(),
        "activationEndDate": (today + timedelta(days=365)).isoformat(),
        "status": "ACTIVE"}, 201)
    school_id = school["id"]  # the primary key, not the optional schoolId
    root.ok("The first role must be Super Admin", "POST",
            f"/api/v1/school-roles/school/{school_id}", {"roleName": "Principal"}, 409)
    principal_role = create_role(root, "IT admin", school_id, "Super Admin")
    root.ok("The Super Admin role cannot be renamed", "PUT",
            f"/api/v1/school-roles/school/{school_id}/{principal_role}",
            {"roleName": "Principal", "status": "ACTIVE"}, 409)
    check("The new school has no modules yet",
          root.call("GET", f"/api/v1/school-modules/{school_id}"), (200, []))

    STATE_FILE.parent.mkdir(exist_ok=True)
    STATE_FILE.write_text(json.dumps(
        {"tag": tag, "schoolId": school_id, "principalRole": principal_role}))

    keys = ", ".join(f"'{key}'" for key in PURCHASED)
    print(f"""
{passed} checks passed. Now run this in MySQL, then run this script with "continue":

INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT s.id, m.id, 'ACTIVE'
FROM schools s
INNER JOIN modules m
    ON m.module_key IN ({keys})
WHERE s.id = {school_id};
""")


def resume():
    if not STATE_FILE.exists():
        sys.exit('Run this script with "start" first.')
    state = json.loads(STATE_FILE.read_text())
    tag, school_id, principal_role = state["tag"], state["schoolId"], state["principalRole"]
    principal_name, teacher_name, accountant_name = (
        f"{job}.{tag}" for job in ("principal", "teacher", "accountant"))

    print(f"\n2. IT admin creates the principal of school {school_id}")
    root = Client().login("IT admin", ROOT_USERNAME, ROOT_PASSWORD)
    purchased = root.ok("IT admin reads the purchased modules", "GET",
                        f"/api/v1/school-modules/{school_id}")
    check("The school has exactly the four purchased modules",
          module_keys(purchased), sorted(PURCHASED))
    mapping = {module["moduleKey"]: module["id"] for module in purchased}
    root.ok("IT admin gives the Super Admin role all four", "PUT",
            f"/api/v1/school-roles/{principal_role}/modules",
            {"schoolModuleMappingIds": list(mapping.values())})
    principal_id = root.ok("IT admin creates the principal", "POST", "/api/v1/users", person(
        principal_name, "Principal", principal_role,
        schoolId=school_id), 201)["id"]

    print("\n3. Principal sets up the staff")
    principal = Client().login("Principal", principal_name, TEST_PASSWORD)
    check_profile(principal, "Principal", "Super Admin", school_id, PURCHASED, None)
    for role_name, first_name, username, keys in (
            ("Teacher", "Teacher", teacher_name, TEACHER_MODULES),
            ("Accountant", "Accountant", accountant_name, ACCOUNTANT_MODULES)):
        new_role = create_role(principal, "Principal", school_id, role_name)
        path = f"/api/v1/school-roles/{new_role}/modules"
        principal.ok(f"Principal gives {role_name} {', '.join(keys)}", "PUT", path,
                     {"schoolModuleMappingIds": [mapping[key] for key in keys]})
        principal.ok("A module the school does not have is rejected", "PUT", path,
                     {"schoolModuleMappingIds": [mapping[keys[0]], 999_999_999]}, 400)
        check(f"The {role_name} role is unchanged by the rejected call",
              module_keys(principal.call("GET", path)[1]), sorted(keys))
        principal.ok(f"Principal creates the {role_name.lower()} without a supervisor",
                     "POST", "/api/v1/users", person(username, first_name, new_role), 201)

    print("\n4. Teacher and accountant log in")
    for role_name, username, keys in (
            ("Teacher", teacher_name, TEACHER_MODULES),
            ("Accountant", accountant_name, ACCOUNTANT_MODULES)):
        user = Client().login(role_name, username, TEST_PASSWORD)
        check_profile(user, role_name, role_name, school_id, keys, principal_id)
        user.ok(f"{role_name} cannot create roles", "POST",
                f"/api/v1/school-roles/school/{school_id}", {"roleName": "Not allowed"}, 403)
        user.ok(f"{role_name} cannot list users", "GET",
                f"/api/v1/users/school/{school_id}", status=403)

    print(f"""
All {passed} checks passed for school {school_id}.
Test users: {principal_name}, {teacher_name}, {accountant_name}
(password: TEST_PASSWORD in this script)
""")


if __name__ == "__main__":
    steps = {"start": start, "continue": resume}
    if len(sys.argv) != 2 or sys.argv[1] not in steps:
        sys.exit(__doc__)
    steps[sys.argv[1]]()
