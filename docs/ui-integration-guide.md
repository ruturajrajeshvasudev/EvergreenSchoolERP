# Evergreen School ERP: API guide for the UI

For the people who build the UI, and for the AI assistant that helps them. It has all 120 APIs of the
backend, what each one expects, what it checks, and what the UI must do.

**How this file was made (28 December 2026):** the field rules and types come from the code of the
backend. Every example is a real request and answer from a test school with invented people. IDs and
dates will be different for you.

**Instructions for an AI assistant**

- Use only the calls in this file. If something is missing here, it does not exist (see "What does
  not exist"). Ask, and do not invent a path or a field.
- Send all requests through the client in section 3. Do not write a second one.
- Read sections 1 to 9 before the first screen. After that, only the section of the module is needed.
- Copy field names and fixed values exactly. They are case-sensitive.

## 1. The basics

| | |
|---|---|
| Base URL | `http://localhost:8080` by default. Keep it in an environment setting |
| UI address | Only one is allowed (CORS): `http://localhost:5173` by default. The backend changes it with `FRONTEND_ORIGIN` |
| Format | JSON, UTF-8. No file uploads. A body can be at most 2 MB |
| Headers | Only `Authorization`, `Content-Type` and `X-XSRF-TOKEN`. The browser blocks other own headers |
| Cookies | Always send `credentials: "include"` |
| Slash at the end | Never. `/api/v1/users/me/` answers 404 |

**Values**

| Kind | Send and receive | Not |
|---|---|---|
| Date | `"2026-12-28"`, years 1900 to 9999 | A number, `28-12-2026`, or `toISOString()`: in India that can be the day before |
| Time | `"08:45"`, 24 hours | `"8:45"`, `"08:45:00"` |
| Month | `2026-12` in the URL | |
| Date and time | Only in answers: `"2026-12-28T11:20:05.123456"`. Indian time without an offset. Only `createdAt` and `updatedAt` of a **school** are UTC and end with `Z` | |
| Money, marks, percentages | A JSON number with at most 2 decimals | `"₹ 500"`, `"1,000"` |
| ID | A whole number | `1.5` answers 400 |
| Fixed value | Exactly the text, such as `"PRESENT"` | `"present"`, or its position `0`: both answer 400 |

**`schoolId`** in a URL is the `id` of the school. A school user takes it from `schoolId` in
`GET /api/v1/users/me`; any other school answers 403. The IT admin has no school, so `schoolId` is
null there: let them select a school from `GET /api/v1/schools` and use its `id`. Do not mix this up
with the field `schoolId` *inside* a school: that is an optional code and is normally null.

**`classId`** always means one class *and* section. Class 9 A and Class 9 B have different IDs. There
is no `sectionId`.

**Unknown fields** in a request are ignored without an error. A typing mistake in an optional field is
therefore not noticed: the value is just not saved.

## 2. Login and session

| | Access token | Refresh token |
|---|---|---|
| Where | In the answer: `accessToken` | HttpOnly cookie `refresh_token`. JavaScript cannot read it |
| Valid | 15 minutes | 7 days after the login. A refresh does not make it longer |
| Used for | `Authorization: Bearer ...` on every call | Only `POST /api/auth/refresh` |

1. **Start of the app:** call refresh. 200: the user is still logged in. 401: show the login page.
2. **Login:** get a CSRF token, then `POST /api/auth/login`, then `GET /api/v1/users/me` for the menu.
3. **A call answers 401:** refresh once, repeat the call once. If the refresh answers 401 too, show the
   login page.
4. **Logout:** `POST /api/auth/logout`, and forget everything that is in memory.

- **CSRF:** only `POST /api/auth/login`, `/refresh` and `/logout` need it. Call `GET /api/auth/csrf` just
  before, and send its `token` in the header `X-XSRF-TOKEN`. All other calls do not need it.
- **Keep the access token in memory**, not in `localStorage`. After a reload, step 1 gives a new one.
- **One refresh at a time.** Every refresh token works only once. If an old one is used again more than
  30 seconds after it was exchanged, the backend takes it for stolen and ends the session. The client in
  section 3 takes care of that, also with several tabs.
- **One session per person.** After a login on a second device, the first one can work until its access
  token ends, and then has to log in again. A logout on one device logs out all of them at once.
- **A password that somebody else set is temporary.** `mustChangePassword` in `GET /api/v1/users/me` is then
  true, and every other call answers 403 until `PUT /api/v1/users/me/password`. Show only that form and the logout.
- **These also end the session at once:** a changed password, a blocked or deleted user, and a school
  that is not active or outside its activation dates. The next call answers 401.
- **On the live server** the cookies are `SameSite=Strict` and HTTPS only. UI and backend must have the
  same main domain, for example `app.example.com` and `api.example.com`.

## 3. The client

Copy this file. It does the login, CSRF, refresh, repeat and errors.

```ts
// api.ts: the only place that talks to the backend.
const BASE_URL = "http://localhost:8080"; // from your environment settings

let accessToken: string | null = null; // only in memory, never in localStorage
let refreshing: Promise<boolean> | null = null;

export class ApiError extends Error {
  status: number;
  fields: Record<string, string>; // for the form, only with 400
  retryAfterSeconds: number;      // only with 429

  constructor(status: number, message: string, fields: Record<string, string> = {}, retryAfterSeconds = 0) {
    super(message);
    this.status = status;
    this.fields = fields;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

async function send(method: string, path: string, body?: unknown, headers: Record<string, string> = {}) {
  return fetch(BASE_URL + path, {
    method,
    credentials: "include", // sends the refresh cookie
    headers: {
      ...(body === undefined ? {} : { "Content-Type": "application/json" }),
      ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      ...headers,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

async function read<T>(response: Response): Promise<T> {
  const text = await response.text(); // 204 has no body
  let data: any = null;
  try { data = text ? JSON.parse(text) : null; } catch { /* not JSON, for example from a proxy */ }
  if (response.ok) return data as T;
  throw new ApiError(response.status, data?.message ?? "Something went wrong. Please try again.",
    data?.errors ?? {}, Number(response.headers.get("Retry-After") ?? 0));
}

// Login, refresh and logout need a CSRF token. Get a new one each time.
async function sendWithCsrf(path: string, body?: unknown) {
  const { token } = await read<{ token: string }>(await send("GET", "/api/auth/csrf"));
  return send("POST", path, body, { "X-XSRF-TOKEN": token });
}

export async function login(username: string, password: string) {
  const session = await read<LoginResponse>(await sendWithCsrf("/api/auth/login", { username, password }));
  accessToken = session.accessToken;
  return session.user;
}

// Also call this once when the app starts. false: show the login page.
export function refresh(): Promise<boolean> {
  refreshing ??= oneTabAtATime(async () => {
    const response = await sendWithCsrf("/api/auth/refresh");
    if (response.status === 401) { accessToken = null; return false; }
    accessToken = (await read<LoginResponse>(response)).accessToken;
    return true;
  }).finally(() => { refreshing = null; });
  return refreshing;
}

// Every refresh token works once, so two tabs must not use the same one
function oneTabAtATime<T>(work: () => Promise<T>): Promise<T> {
  return globalThis.navigator?.locks
    ? navigator.locks.request("evergreen-refresh", work) as Promise<T>
    : work();
}

export async function logout() {
  await sendWithCsrf("/api/auth/logout");
  accessToken = null;
}

export async function api<T>(method: string, path: string, body?: unknown): Promise<T> {
  let response = await send(method, path, body);
  if (response.status === 401 && await refresh()) {
    response = await send(method, path, body); // once more, with the new token
  }
  return read<T>(response);
}
```

```ts
const me = await api<UserProfileResponse>("GET", "/api/v1/users/me");
const page = await api<Page<StudentSummaryResponse>>("GET",
  `/api/v1/students/school/${me.schoolId}?${new URLSearchParams({ page: "0", size: "20", search })}`);
```

Put text into a URL only with `URLSearchParams` or `encodeURIComponent`.

## 4. Errors

Every error has a `message` that is written for the user. Show it as it is. The other fields are not
always there.

```json
{
  "detail": "Please check the values you entered.",
  "status": 400,
  "title": "Validation Failed",
  "errors": {
    "firstName": "First name is required.",
    "guardians": "At least one guardian is required."
  },
  "message": "Please check the values you entered."
}
```

`errors` is only there for wrong fields. The keys are the paths of the fields, also inside a list:
`guardians[0].mobile`. Some checks are about several fields together and have a name of their own, such as
`onePrimaryContact`. They are listed with each call. **Show every key that does not belong to an input
above the form**, otherwise the user sees no reason.

A value of the wrong kind, such as a wrong fixed value or a broken date, answers 400 with only a `message` and
without `errors`, for example `Invalid value for dateOfBirth.`

| Status | Meaning | What the UI does |
|---|---|---|
| 400 | A value is missing or wrong | Mark the fields in `errors`, or show `message` |
| 401 | Not logged in, or the session ended | Refresh once, then the login page. At the login: wrong name or password |
| 403 | No permission, another school, or the module is not purchased | Show `message`. Do not repeat, do not log out |
| 404 | Not there, or it belongs to another school | Show `message`, and load the list again |
| 409 | Does not fit the saved data: a duplicate, an archived year, a locked class, or somebody was faster | Show `message`, keep the form open |
| 429 | Too many calls | Wait the seconds in `Retry-After`. Do not repeat before |
| 500, 503 | A fault in the backend | Show `message`, and let the user try again |

**A 409 that asks for a confirmation.** In three calls the backend first refuses, because data would be
lost. The message then has the words "Please confirm". Ask the user, and send the same request again
with the parameter. For every other 409 this parameter does not help.

| Call | Parameter |
|---|---|
| `PUT .../timetable/school/{schoolId}/timings` | `?removeLessons=true` |
| `PUT .../exams/.../classes/{classId}/subjects` | `?removeMarks=true` |
| `PUT .../exams/school/{schoolId}/grades` | `?changeLockedResults=true` |

**Limits**

| What | Limit |
|---|---|
| All calls of one user | 100 in 1 minute |
| Calls without a login, per IP address | 300 in 1 minute |
| Logins per IP address | 60 in 1 minute |
| Wrong passwords for one person | 5 in 15 minutes, then also the right one has to wait |

So wait about 300 ms while the user types in a search, and never load details in a loop over a list.

## 5. Saving

- **`PUT` replaces the whole record.** Load it, change it, and send all fields back. An optional field that
  is left out becomes empty. Where a call keeps something, it is written there.
- **`PATCH`** changes only the one thing in its name.
- **All or nothing.** If one row of a list is wrong, nothing is saved.
- **Disable the button while a request is running.** Two equal payments are two payments.
- **Do not repeat a `POST` by yourself** after a lost connection. Load the data first, to see if it was saved.
- **Many calls answer only with a `message`, without the new ID:** roles, classes, subjects, fee types,
  fee structures, leave types, holidays, timings and lessons. Load the list again after saving.
- `204` has no body. Do not parse it.

## 6. Lists

| Kind | Lists | |
|---|---|---|
| In pages | Schools, users, students, dues, receipts, leaves, approvals, balances, attendance report | `?page=0&size=20`. The first page is **0**, and `size` is at most 100 |
| Complete | All others | The answer is a plain array. Search, sort and pages are done in the UI |

Of a page, use `content`, `number`, `size`, `totalElements` and `totalPages`. The answer also has other
fields of the framework (`pageable`, `sort`, ...). They are left out in the examples.

Only `GET /api/v1/schools` can be sorted. Every other list has a fixed order.

**Academic year:** without `yearId` it is always the current year. An `ARCHIVED` year can be read but not
changed (409), so hide the edit buttons. The years come from `GET .../academics/school/{schoolId}/options`.

## 7. Who sees what

There are four kinds of rights. All of them come from `GET /api/v1/users/me`, and this is the only place
to build the menu from. **The menu only helps the user. The backend checks every call again.**

| Right | How to see it | What it gives |
|---|---|---|
| IT admin | `itAdmin: true` | Every school. No own leave, attendance or class |
| Super Admin (principal) | `roles` has `roleName` = `"Super Admin"` | Events, timings, exams, promotions |
| Module | `modules` has the `moduleKey` | The screens of that module, completely. There is no "read only" |
| Employee | The flags below | Own leave, timetable, marks of the own classes. No role is needed |

| Screen | Show it when |
|---|---|
| Schools, all modules | `itAdmin` |
| Users | module `USER_MANAGEMENT`. With `HRMS` only the list and the details |
| Roles and their modules | module `ROLE_MANAGEMENT` |
| Years, classes, subjects | module `ACADEMIC_MGMT` |
| Students | module `STUDENT_MGMT` |
| Fees | module `FEE_MGMT` |
| Leave types, all leaves, staff attendance, holidays, HR settings | module `HRMS` |
| My leave, my attendance, holidays | `hrmsEnabled`, and not `itAdmin` |
| Leave approvals | `hrmsEnabled`, and `manager` or module `HRMS` |
| Attendance of my class | `attendanceEnabled` and `classTeacher`. The classes are in `classTeacherOf` |
| Calendar | Always. "Create event" only for the Super Admin and the IT admin |
| Timetable | `timetableEnabled`. The timings can be changed by the Super Admin and the IT admin |
| Exams and marks | `examinationEnabled`. Exams are created by the Super Admin and the IT admin |
| Promotion of my class | `classTeacher`. The list of all classes only for the Super Admin and the IT admin |

The IT admin has every module in `modules`, but the flags such as `hrmsEnabled` are false, because they are
about the own school. For the IT admin, use `itAdmin` instead of the flags.

The answers of the timetable, exams and promotion also have `canEdit`, `canSetSubjects`, `canLock`,
`canEnterMarks`, `canRequest` and `canApprove`. Use them to show or hide the buttons of that screen.

**Where the dropdowns come from.** Some lists need another right than the screen that uses them. When the list
answers 403, hide that field and explain it. Do not show an error page.

| Dropdown | Call | Needs |
|---|---|---|
| Year, class | `GET .../academics/school/{schoolId}/options` | Module `ACADEMIC_MGMT`, `STUDENT_MGMT`, `ATTENDANCE` or `FEE_MGMT` |
| Class, for a teacher without a role | `classTeacherOf` in `GET /api/v1/users/me`, and `GET .../subjects/mine` | Nothing. There is no list of all classes for them |
| Teacher | `GET .../academics/school/{schoolId}/subjects/teachers` | Module `ACADEMIC_MGMT` |
| Role of a user | `GET /api/v1/school-roles/school/{schoolId}` | Module `ROLE_MANAGEMENT`. **A person with only `USER_MANAGEMENT` gets 403.** Then leave `roleIds` out |
| Reporting manager, employee | `GET /api/v1/users/school/{schoolId}` | Module `USER_MANAGEMENT` or `HRMS` |
| Leave type, for an employee | `GET /api/v1/hrms/me/leave-balance` | Nothing |
| New class of a promotion | `nextClasses` in the answer of the class | Nothing |

## 8. The order of the work

A new school must be set up in this order. Every step needs the one before.

1. IT admin: create the school.
2. IT admin: set the purchased modules. **In the database, there is no API:** the academic year.
3. IT admin: select the modules of the role `Super Admin`, and create the principal with it. The
   backend made this role together with the school.
4. Principal: roles, then users.
5. Classes, then subjects with their teachers.
6. Students, always with a year and a class.
7. Fees: types → structures → assign to students → payments. Registering a student charges nothing.
8. HR: settings, leave types, holidays.
9. Timetable: timings → lessons.
10. Exams: grades → exam → open → what each subject is out of → marks → lock → report cards.
11. End of the year: next year (database) → promotion → switch the year (database).

## 9. What does not exist

Do not build a button for these. There is no API.

- Forgotten password by email. Somebody with `USER_MANAGEMENT` or the IT admin sets a new one, see section 11
- Adding or switching an academic year
- Deleting a role, class, subject, student, fee type, fee structure or leave type. Make it `INACTIVE` (a
  student: change the status)
- Changing, refunding or deleting a payment
- Changing a username, or moving a user to another school
- Undoing a promotion
- Files, photos, PDF receipts and PDF report cards. The UI prints them from the data
- Messages, library and expenses. Their modules exist, but have no APIs yet
- Notifications. Load the data again when needed

## 10. Login APIs

The flow is in section 2. The client in section 3 uses these calls.

| Action | Call | Who |
|---|---|---|
| Get a CSRF token | `GET /api/auth/csrf` | Everybody, without a login |
| Log in | `POST /api/auth/login` | Everybody, without a login |
| Get a new access token | `POST /api/auth/refresh` | Everybody with the refresh cookie |
| Log out | `POST /api/auth/logout` | Everybody, without a login |
| End my session, with the access token | `POST /api/auth/logout-all` | Every logged-in user |
| My account | `GET /api/auth/me` | Every logged-in user |
| First admin of an empty installation | `POST /api/auth/register` | Only with the secret of the server |

### Get a CSRF token

`GET /api/auth/csrf`

**Who:** Everybody, without a login. **Answer:** `200`, `{ headerName, parameterName, token }`

- Also sets the cookie `XSRF-TOKEN`. Take the token from the answer: the UI cannot read a cookie of another address.

```http
GET /api/auth/csrf
```

`200`:

```json
{
  "headerName": "X-XSRF-TOKEN", "parameterName": "_csrf",
  "token": "d7d8f64b-1040-4343-bc95-93d7d36374ee"
}
```

### Log in

`POST /api/auth/login`

**Who:** Everybody, without a login. **Answer:** `200`, `LoginResponse`

Body: `LoginRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `username` | `string` | yes | at most 100 characters; not only spaces |
| `password` | `string` | yes | at most 72 characters; not only spaces |

- Needs the header `X-XSRF-TOKEN`.
- Sets the cookies `refresh_token` and `known_device`.
- 401 is the same for a wrong name, a wrong password, a blocked user and a closed school. Do not guess the reason.
- The username is not case-sensitive. The password is.

```http
POST /api/auth/login
Content-Type: application/json

{"username": "asha.rao", "password": "Password@12345"}
```

`200`:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJqdGk...", "tokenType": "Bearer", "expiresIn": 900,
  "user": {
    "id": 2, "schoolId": 1, "firstName": "Asha", "lastName": "Rao", "username": "asha.rao",
    "email": null, "mobile": "0000000001", "status": "ACTIVE",
    "lastLogin": "2026-12-28T22:46:27.954547", "createdBy": 1, "modifiedBy": 1,
    "createdAt": "2026-12-28T22:46:27.284871", "updatedAt": "2026-12-28T22:46:27.290618"
  }
}
```

### Get a new access token

`POST /api/auth/refresh`

**Who:** Everybody with the refresh cookie. **Answer:** `200`, `LoginResponse`

- No body. Needs the header `X-XSRF-TOKEN` and the cookie.
- The answer is the same as at the login.

```http
POST /api/auth/refresh
```

`200`:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJqdGk...", "tokenType": "Bearer", "expiresIn": 900,
  "user": {
    "id": 4, "schoolId": 1, "firstName": "Neha", "lastName": "Shah", "username": "neha.shah",
    "email": null, "mobile": "0000000003", "status": "ACTIVE",
    "lastLogin": "2026-12-28T22:46:35.433354", "createdBy": 2, "modifiedBy": 2,
    "createdAt": "2026-12-28T22:46:28.824882", "updatedAt": "2026-12-28T22:46:29.292959"
  }
}
```

### Log out

`POST /api/auth/logout`

**Who:** Everybody, without a login. **Answer:** `204`, `no body`

- No body. Needs the header `X-XSRF-TOKEN`. Ends the session on all devices.

```http
POST /api/auth/logout
```

### End my session, with the access token

`POST /api/auth/logout-all`

**Who:** Every logged-in user. **Answer:** `204`, `no body`

- The same result as logout, but it needs the access token and no CSRF token. Normally use logout.

```http
POST /api/auth/logout-all
```

### My account

`GET /api/auth/me`

**Who:** Every logged-in user. **Answer:** `200`, `UserResponse`

- Only the account. For the menu use `GET /api/v1/users/me`: it has the roles and modules.

```http
GET /api/auth/me
```

`200`:

```json
{
  "id": 3, "schoolId": 1, "firstName": "Ravi", "lastName": "Kumar", "username": "ravi.kumar",
  "email": "ravi@example.com", "mobile": "0000000001", "status": "ACTIVE",
  "lastLogin": "2026-12-28T22:46:31.514008", "createdBy": 2, "modifiedBy": 2,
  "createdAt": "2026-12-28T22:46:28.503984", "updatedAt": "2026-12-28T22:46:28.509664"
}
```

### First admin of an empty installation

`POST /api/auth/register`

**Who:** Only with the secret of the server. **Answer:** `201`, `UserResponse`

Body: `AdminRegistrationRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `firstName` | `string` | yes | at most 100 characters; not only spaces |
| `lastName` | `string` | yes | at most 100 characters; not only spaces |
| `username` | `string` | yes | at most 100 characters; not only spaces |
| `password` | `string` | yes | 12 to 72 characters; not only spaces |

- **Not for the UI.** It works only while the database has no admin, with the header `X-Bootstrap-Secret`.

```http
POST /api/auth/register
Content-Type: application/json

{"firstName": "First", "lastName": "Admin", "username": "root2", "password": "Password@12345"}
```

`201`:

```json
{
  "id": 7, "schoolId": null, "firstName": "First", "lastName": "Admin", "username": "root2",
  "email": null, "mobile": null, "status": "ACTIVE", "lastLogin": null, "createdBy": null,
  "modifiedBy": null, "createdAt": "2026-12-28T22:46:36.480597",
  "updatedAt": "2026-12-28T22:46:36.480597"
}
```

## 11. My profile and users

A user belongs to one school. The reporting manager (supervisor) decides about their leave.

`Super Admin` is the fixed role of the principal. Only the IT admin can give or remove it, or block, unblock
or delete somebody who has it (403).

| Action | Call | Who |
|---|---|---|
| My profile, for the menu | `GET /api/v1/users/me` | Every logged-in user |
| Change my password | `PUT /api/v1/users/me/password` | Every logged-in user |
| Users of a school | `GET /api/v1/users/school/{schoolId}` | Module `USER_MANAGEMENT` or `HRMS`, or IT admin |
| One user | `GET /api/v1/users/{id}` | Module `USER_MANAGEMENT` or `HRMS`, or IT admin |
| Create a user | `POST /api/v1/users` | Module `USER_MANAGEMENT`, or IT admin |
| Update a user | `PUT /api/v1/users/{id}` | Module `USER_MANAGEMENT`, or IT admin |
| Set the password of somebody else | `PUT /api/v1/users/{id}/password` | Module `USER_MANAGEMENT`, or IT admin |
| Block a user | `PATCH /api/v1/users/{id}/block` | Module `USER_MANAGEMENT`, or IT admin |
| Unblock a user | `PATCH /api/v1/users/{id}/unblock` | Module `USER_MANAGEMENT`, or IT admin |
| Delete a user | `DELETE /api/v1/users/{id}` | Module `USER_MANAGEMENT`, or IT admin |

### My profile, for the menu

`GET /api/v1/users/me`

**Who:** Every logged-in user. **Answer:** `200`, `UserProfileResponse`

- Call it after the login and after each start. See section 7.
- `supervisor` is null for the Super Admin and the IT admin.
- `hrmsEnabled`, `attendanceEnabled`, `timetableEnabled` and `examinationEnabled`: the school has purchased the module.
- `manager`: somebody reports to this person.

```http
GET /api/v1/users/me
```

`200`:

```json
{
  "id": 3, "username": "ravi.kumar", "firstName": "Ravi", "lastName": "Kumar",
  "email": "ravi@example.com", "mobile": "0000000001", "schoolId": 1,
  "schoolName": "Green Valley School", "itAdmin": false, "mustChangePassword": false, "manager": false,
  "hrmsEnabled": true,
  "attendanceEnabled": true, "timetableEnabled": true, "examinationEnabled": true,
  "classTeacher": true,
  "classTeacherOf": [
    {
      "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
      "yearName": "2026-2027"
    }
  ],
  "supervisor": {
    "id": 2, "employeeCode": "EMP-001", "firstName": "Asha", "lastName": "Rao", "department": null,
    "designation": "Principal"
  },
  "roles": [], "modules": []
}
```

### Change my password

`PUT /api/v1/users/me/password`

**Who:** Every logged-in user. **Answer:** `200`, `Message`

Body: `PasswordUpdateRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `currentPassword` | `string` | yes | not only spaces |
| `newPassword` | `string` | yes | 12 to 72 characters; not only spaces |

- The session ends. Show the login page after the answer.
- 400 when the current password is wrong, or the new one is the same.
- Letters such as `é` count as 2: at most 72 bytes.

```http
PUT /api/v1/users/me/password
Content-Type: application/json

{"currentPassword": "Password@12345", "newPassword": "NewPassword@6789"}
```

`200`:

```json
{"message": "Password changed successfully. Please log in again."}
```

### Users of a school

`GET /api/v1/users/school/{schoolId}`

**Who:** Module `USER_MANAGEMENT` or `HRMS`, or IT admin. **Answer:** `200`, `Page<UserSummaryResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- Active and blocked users, the newest first. There is no search in this API.
- Address, date of birth and emergency contact are only in the details.
- `fixedRole` of a role is true for `Super Admin`. Only the IT admin can change the person who has it.

```http
GET /api/v1/users/school/1?page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 5, "schoolId": 1, "employeeCode": "EMP-104", "firstName": "Vijay", "lastName": "Joshi",
      "username": "vijay.joshi", "email": null, "mobile": "0000000001", "gender": "MALE",
      "department": null, "designation": null, "staffType": "NON_TEACHING", "employmentType": null,
      "employmentStatus": "ACTIVE", "joiningDate": null, "reportingManagerId": 2, "status": "ACTIVE",
      "lastLogin": null, "roles": [{"id": 3, "roleName": "HR", "status": "ACTIVE"}]
    }
  ],
  "number": 0, "size": 20, "totalElements": 4, "totalPages": 1
}
```

### One user

`GET /api/v1/users/{id}`

**Who:** Module `USER_MANAGEMENT` or `HRMS`, or IT admin. **Answer:** `200`, `UserDetailsResponse`

```http
GET /api/v1/users/3
```

`200`:

```json
{
  "id": 3, "schoolId": 1, "firstName": "Ravi", "lastName": "Kumar", "username": "ravi.kumar",
  "email": "ravi@example.com", "mobile": "0000000001", "gender": "MALE", "dateOfBirth": "1990-05-01",
  "address": "12 MG Road, Pune", "employeeCode": "EMP-102", "department": "Science",
  "designation": "Maths Teacher", "staffType": "TEACHING", "employmentType": "FULL_TIME",
  "joiningDate": "2024-06-01", "relievingDate": null, "reportingManagerId": 2,
  "employmentStatus": "ACTIVE", "emergencyContactName": "Meena Kumar",
  "emergencyContactNumber": "0000000002", "status": "ACTIVE", "lastLogin": null, "roles": [],
  "createdBy": 2, "createdAt": "2026-12-28T22:46:28.503984", "modifiedBy": 2,
  "updatedAt": "2026-12-28T22:46:28.509664"
}
```

### Create a user

`POST /api/v1/users`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `201`, `UserDetailsResponse`

Body: `UserRegistrationRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `schoolId` | `number` | no |  |
| `firstName` | `string` | yes | at most 100 characters; not only spaces |
| `lastName` | `string` | yes | at most 100 characters; not only spaces |
| `username` | `string` | yes | at most 100 characters; not only spaces |
| `password` | `string` | yes | 12 to 72 characters; not only spaces |
| `gender` | `Gender` | yes | one of the values of Gender |
| `mobile` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 20 characters; not only spaces |
| `email` | `string` | no | email; at most 150 characters |
| `dateOfBirth` | `DateText` | no | before today |
| `address` | `string` | no | at most 500 characters |
| `employeeCode` | `string` | no | at most 50 characters |
| `department` | `string` | no | at most 100 characters |
| `designation` | `string` | no | at most 100 characters |
| `staffType` | `StaffType` | no | one of the values of StaffType |
| `employmentType` | `EmploymentType` | no | one of the values of EmploymentType |
| `joiningDate` | `DateText` | no |  |
| `relievingDate` | `DateText` | no |  |
| `reportingManagerId` | `number` | no | more than 0 |
| `employmentStatus` | `EmploymentStatus` | no | one of the values of EmploymentStatus |
| `emergencyContactName` | `string` | no | at most 150 characters |
| `emergencyContactNumber` | `string` | no | phone: digits, spaces, `+ - ( )`, 7 to 20 characters |
| `roleIds` | `number[]` | no | at most 1 item: a person has only one role |

Checks over several fields. The name is the key in `errors`:

- `genderSelected`: Gender must be MALE, FEMALE or OTHER.
- `validEmploymentPeriod`: Relieving date must be on or after the joining date.

- `201`, or `200` when a deleted user with this username came back with the new details.
- The IT admin must send `schoolId`. All others leave it out.
- `reportingManagerId` left out: the Super Admin of the school. For the Super Admin it must be left out.
- 409: the username is used, also in another school, or the user is blocked, or the school has no Super Admin yet.
- The password is given to the person by hand. No email is sent. It is temporary: see section 2.

```http
POST /api/v1/users
Content-Type: application/json

{
  "firstName": "Ravi", "lastName": "Kumar", "username": "ravi.kumar", "password": "Password@12345",
  "gender": "MALE", "mobile": "0000000001", "roleIds": [], "email": "ravi@example.com",
  "dateOfBirth": "1990-05-01", "address": "12 MG Road, Pune", "employeeCode": "EMP-102",
  "department": "Science", "designation": "Maths Teacher", "staffType": "TEACHING",
  "employmentType": "FULL_TIME", "joiningDate": "2024-06-01", "relievingDate": null,
  "reportingManagerId": 2, "employmentStatus": "ACTIVE", "emergencyContactName": "Meena Kumar",
  "emergencyContactNumber": "0000000002"
}
```

`201`:

```json
{
  "id": 3, "schoolId": 1, "firstName": "Ravi", "lastName": "Kumar", "username": "ravi.kumar",
  "email": "ravi@example.com", "mobile": "0000000001", "gender": "MALE", "dateOfBirth": "1990-05-01",
  "address": "12 MG Road, Pune", "employeeCode": "EMP-102", "department": "Science",
  "designation": "Maths Teacher", "staffType": "TEACHING", "employmentType": "FULL_TIME",
  "joiningDate": "2024-06-01", "relievingDate": null, "reportingManagerId": 2,
  "employmentStatus": "ACTIVE", "emergencyContactName": "Meena Kumar",
  "emergencyContactNumber": "0000000002", "status": "ACTIVE", "lastLogin": null, "roles": [],
  "createdBy": 2, "createdAt": "2026-12-28T22:46:28.503984", "modifiedBy": 2,
  "updatedAt": "2026-12-28T22:46:28.509664"
}
```

### Update a user

`PUT /api/v1/users/{id}`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `200`, `UserDetailsResponse`

Body: `UserUpdateRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `firstName` | `string` | yes | at most 100 characters; not only spaces |
| `lastName` | `string` | yes | at most 100 characters; not only spaces |
| `gender` | `Gender` | yes | one of the values of Gender |
| `mobile` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 20 characters; not only spaces |
| `email` | `string` | no | email; at most 150 characters |
| `dateOfBirth` | `DateText` | no | before today |
| `address` | `string` | no | at most 500 characters |
| `employeeCode` | `string` | no | at most 50 characters |
| `department` | `string` | no | at most 100 characters |
| `designation` | `string` | no | at most 100 characters |
| `staffType` | `StaffType` | no | one of the values of StaffType |
| `employmentType` | `EmploymentType` | no | one of the values of EmploymentType |
| `joiningDate` | `DateText` | no |  |
| `relievingDate` | `DateText` | no |  |
| `reportingManagerId` | `number` | no | more than 0 |
| `employmentStatus` | `EmploymentStatus` | no | one of the values of EmploymentStatus |
| `emergencyContactName` | `string` | no | at most 150 characters |
| `emergencyContactNumber` | `string` | no | phone: digits, spaces, `+ - ( )`, 7 to 20 characters |
| `roleIds` | `number[]` | no | at most 1 item: a person has only one role |

Checks over several fields. The name is the key in `errors`:

- `genderSelected`: Gender must be MALE, FEMALE or OTHER.
- `validEmploymentPeriod`: Relieving date must be on or after the joining date.

- Replaces the profile. Username and password cannot be changed here.
- These stay when they are left out: `roleIds`, `reportingManagerId`, `employmentStatus`. `roleIds: []` takes the role away.
- Nobody can change their own roles (403), or report to somebody of their own team (400).
- The Super Admin can only be changed by the IT admin (403), also when it is their own profile. Their own password they change themselves.

```http
PUT /api/v1/users/4
Content-Type: application/json

{
  "firstName": "Neha", "lastName": "Shah", "gender": "FEMALE", "mobile": "0000000003",
  "employeeCode": "EMP-103", "department": "Languages", "staffType": "TEACHING",
  "reportingManagerId": 2, "roleIds": []
}
```

`200`:

```json
{
  "id": 4, "schoolId": 1, "firstName": "Neha", "lastName": "Shah", "username": "neha.shah",
  "email": null, "mobile": "0000000003", "gender": "FEMALE", "dateOfBirth": null, "address": null,
  "employeeCode": "EMP-103", "department": "Languages", "designation": null, "staffType": "TEACHING",
  "employmentType": null, "joiningDate": null, "relievingDate": null, "reportingManagerId": 2,
  "employmentStatus": "ACTIVE", "emergencyContactName": null, "emergencyContactNumber": null,
  "status": "ACTIVE", "lastLogin": null, "roles": [], "createdBy": 2,
  "createdAt": "2026-12-28T22:46:28.824882", "modifiedBy": 2,
  "updatedAt": "2026-12-28T22:46:29.292959"
}
```

### Set the password of somebody else

`PUT /api/v1/users/{id}/password`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `200`, `Message`

Body: `PasswordResetRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `newPassword` | `string` | yes | 12 to 72 characters; not only spaces |

- For a forgotten password. The person is logged out everywhere, and has to choose an own password after the login. No email is sent: give the password by hand.
- A blocked user stays blocked.
- 400 for your own account: use "Change my password". 403 for the Super Admin, unless you are the IT admin.
- Letters such as `é` count as 2: at most 72 bytes.

```http
PUT /api/v1/users/3/password
Content-Type: application/json

{"newPassword": "NewPassword@6789"}
```

`200`:

```json
{"message": "Password set successfully."}
```

### Block a user

`PATCH /api/v1/users/{id}/block`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `200`, `Message`

- No body. The person is logged out at once. Not possible for yourself (400).

```http
PATCH /api/v1/users/6/block
```

`200`:

```json
{"message": "User blocked successfully."}
```

### Unblock a user

`PATCH /api/v1/users/{id}/unblock`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `200`, `Message`

- No body.

```http
PATCH /api/v1/users/6/unblock
```

`200`:

```json
{"message": "User unblocked successfully."}
```

### Delete a user

`DELETE /api/v1/users/{id}`

**Who:** Module `USER_MANAGEMENT`, or IT admin. **Answer:** `204`, `no body`

- The person is logged out and leaves the lists. Not possible for yourself (400).
- Creating the same username again brings the user back.

```http
DELETE /api/v1/users/6
```

## 12. Schools and modules

Only for the IT admin, except for the own school.

| Action | Call | Who |
|---|---|---|
| All schools | `GET /api/v1/schools` | IT admin only |
| One school | `GET /api/v1/schools/{id}` | Users of this school, IT admin |
| Create a school | `POST /api/v1/schools` | IT admin only |
| Update a school | `PUT /api/v1/schools/{id}` | IT admin only |
| Delete a school | `DELETE /api/v1/schools/{id}` | IT admin only |
| All modules of the system | `GET /api/v1/modules` | IT admin only |
| Modules that a school has purchased | `GET /api/v1/school-modules/{schoolId}` | Module `ROLE_MANAGEMENT`, or IT admin |
| Set the modules that a school has purchased | `PUT /api/v1/school-modules/{schoolId}` | IT admin only |

### All schools

`GET /api/v1/schools`

**Who:** IT admin only. **Answer:** `200`, `Page<SchoolResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |
| `sortBy` | `string` | `id` |  |
| `direction` | `"ASC" / "DESC"` | `DESC` |  |

- `sortBy` is the name of a field, such as `schoolName`. `setupStatus` cannot be sorted.
- `setupStatus` is what the IT admin still has to do: `MODULES_MISSING`, then `PRINCIPAL_MISSING`, then `COMPLETE`.

```http
GET /api/v1/schools?page=0&size=20&sortBy=id&direction=DESC
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 1, "schoolId": null, "schoolName": "Green Valley School", "addressLine1": "1 Test Road",
      "addressLine2": null, "city": "Pune", "state": "Maharashtra", "country": "India",
      "pincode": "411001", "contactPerson": "Office", "contactNumber": "+91 00000 00001",
      "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
      "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01",
      "activationEndDate": "2027-12-31", "status": "ACTIVE", "setupStatus": "COMPLETE",
      "createdAt": "2026-12-28T17:16:25.969928Z", "updatedAt": "2026-12-28T17:16:25.969969Z"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

### One school

`GET /api/v1/schools/{id}`

**Who:** Users of this school, IT admin. **Answer:** `200`, `SchoolResponse`

```http
GET /api/v1/schools/1
```

`200`:

```json
{
  "id": 1, "schoolId": null, "schoolName": "Green Valley School", "addressLine1": "1 Test Road",
  "addressLine2": null, "city": "Pune", "state": "Maharashtra", "country": "India",
  "pincode": "411001", "contactPerson": "Office", "contactNumber": "+91 00000 00001",
  "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
  "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01", "activationEndDate": "2027-12-31",
  "status": "ACTIVE", "setupStatus": "COMPLETE", "createdAt": "2026-12-28T17:16:25.969928Z",
  "updatedAt": "2026-12-28T17:16:25.969969Z"
}
```

### Create a school

`POST /api/v1/schools`

**Who:** IT admin only. **Answer:** `201`, `SchoolResponse`

Body: `SchoolCreateRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `schoolName` | `string` | yes | at most 200 characters; not only spaces |
| `addressLine1` | `string` | yes | at most 255 characters; not only spaces |
| `addressLine2` | `string` | no | at most 255 characters |
| `city` | `string` | yes | at most 100 characters; not only spaces |
| `state` | `string` | yes | at most 100 characters; not only spaces |
| `country` | `string` | yes | at most 100 characters; not only spaces |
| `pincode` | `string` | yes | at most 20 characters; not only spaces |
| `contactPerson` | `string` | yes | at most 150 characters; not only spaces |
| `contactNumber` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 25 characters; not only spaces |
| `email` | `string` | yes | email; at most 150 characters; not only spaces |
| `website` | `string` | no | at most 255 characters |
| `board` | `string` | yes | at most 50 characters; not only spaces |
| `schoolPackage` | `string` | yes | at most 50 characters; not only spaces |
| `activationStartDate` | `DateText` | yes |  |
| `activationEndDate` | `DateText` | yes |  |
| `status` | `SchoolStatus` | yes | one of the values of SchoolStatus |

Checks over several fields. The name is the key in `errors`:

- `validDateRange`: activationEndDate must be on or after activationStartDate

- The email must be new (409).
- After this the school still needs its modules and the academic year, see section 8.

```http
POST /api/v1/schools
Content-Type: application/json

{
  "schoolName": "Green Valley School", "addressLine1": "1 Test Road", "addressLine2": null,
  "city": "Pune", "state": "Maharashtra", "country": "India", "pincode": "411001",
  "contactPerson": "Office", "contactNumber": "+91 00000 00001",
  "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
  "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01", "activationEndDate": "2027-12-31",
  "status": "ACTIVE"
}
```

`201`:

```json
{
  "id": 1, "schoolId": null, "schoolName": "Green Valley School", "addressLine1": "1 Test Road",
  "addressLine2": null, "city": "Pune", "state": "Maharashtra", "country": "India",
  "pincode": "411001", "contactPerson": "Office", "contactNumber": "+91 00000 00001",
  "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
  "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01", "activationEndDate": "2027-12-31",
  "status": "ACTIVE", "setupStatus": "MODULES_MISSING", "createdAt": "2026-12-28T17:16:25.969928Z",
  "updatedAt": "2026-12-28T17:16:25.969969Z"
}
```

### Update a school

`PUT /api/v1/schools/{id}`

**Who:** IT admin only. **Answer:** `200`, `SchoolResponse`

Body: `SchoolUpdateRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `schoolName` | `string` | yes | at most 200 characters; not only spaces |
| `addressLine1` | `string` | yes | at most 255 characters; not only spaces |
| `addressLine2` | `string` | no | at most 255 characters |
| `city` | `string` | yes | at most 100 characters; not only spaces |
| `state` | `string` | yes | at most 100 characters; not only spaces |
| `country` | `string` | yes | at most 100 characters; not only spaces |
| `pincode` | `string` | yes | at most 20 characters; not only spaces |
| `contactPerson` | `string` | yes | at most 150 characters; not only spaces |
| `contactNumber` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 25 characters; not only spaces |
| `email` | `string` | yes | email; at most 150 characters; not only spaces |
| `website` | `string` | no | at most 255 characters |
| `board` | `string` | yes | at most 50 characters; not only spaces |
| `schoolPackage` | `string` | yes | at most 50 characters; not only spaces |
| `activationStartDate` | `DateText` | yes |  |
| `activationEndDate` | `DateText` | yes |  |
| `status` | `SchoolStatus` | yes | one of the values of SchoolStatus |

Checks over several fields. The name is the key in `errors`:

- `validDateRange`: activationEndDate must be on or after activationStartDate

- **Nobody of the school can log in** when `status` is not `ACTIVE`, or today is outside the activation dates. Ask before saving that.

```http
PUT /api/v1/schools/1
Content-Type: application/json

{
  "schoolName": "Green Valley School", "addressLine1": "1 Test Road", "addressLine2": null,
  "city": "Mumbai", "state": "Maharashtra", "country": "India", "pincode": "411001",
  "contactPerson": "Office", "contactNumber": "+91 00000 00001",
  "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
  "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01", "activationEndDate": "2027-12-31",
  "status": "ACTIVE"
}
```

`200`:

```json
{
  "id": 1, "schoolId": null, "schoolName": "Green Valley School", "addressLine1": "1 Test Road",
  "addressLine2": null, "city": "Mumbai", "state": "Maharashtra", "country": "India",
  "pincode": "411001", "contactPerson": "Office", "contactNumber": "+91 00000 00001",
  "email": "office@green-valley.example.com", "website": null, "board": "CBSE",
  "schoolPackage": "PREMIUM", "activationStartDate": "2026-01-01", "activationEndDate": "2027-12-31",
  "status": "ACTIVE", "setupStatus": "COMPLETE", "createdAt": "2026-12-28T17:16:25.969928Z",
  "updatedAt": "2026-12-28T17:16:26.438827Z"
}
```

### Delete a school

`DELETE /api/v1/schools/{id}`

**Who:** IT admin only. **Answer:** `204`, `no body`

- Everybody of the school is logged out. There is no API to bring it back, so ask twice.

```http
DELETE /api/v1/schools/2
```

### All modules of the system

`GET /api/v1/modules`

**Who:** IT admin only. **Answer:** `200`, `ModuleResponse[]`

- Show `moduleName` and `description` as they come. Offer only modules with the status `ACTIVE`.
- `alwaysIncluded`: every school needs it, so select it and do not let it be removed. The backend does not
  refuse a list without it.

```http
GET /api/v1/modules
```

`200`, shortened:

```json
[
  {
    "id": 1, "moduleKey": "STUDENT_MGMT", "moduleName": "Student Management", "status": "ACTIVE",
    "description": "Admissions, profiles and promotion", "alwaysIncluded": false
  }
]
```

### Modules that a school has purchased

`GET /api/v1/school-modules/{schoolId}`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `SchoolModuleResponse[]`

- `id` is the **module mapping ID** that the modules of a role need. It is not the `moduleId`.

```http
GET /api/v1/school-modules/1
```

`200`, shortened:

```json
[
  {
    "id": 10, "schoolId": 1, "moduleId": 1, "moduleKey": "STUDENT_MGMT",
    "moduleName": "Student Management", "status": "ACTIVE"
  }
]
```

### Set the modules that a school has purchased

`PUT /api/v1/school-modules/{schoolId}`

**Who:** IT admin only. **Answer:** `200`, `Message`

Body: `UpdateSchoolModulesRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `moduleIds` | `number[]` | yes |  |

- Send the **complete** list. A module that is left out is switched off, and `[]` switches off all.
- The IDs are `id` from `GET /api/v1/modules`, not the module mapping ID.
- It works at once, also for people who are logged in. Ask before a module is switched off.
- No data is deleted. When the module is purchased again, the roles that had it have it again.
- 400 when an ID does not exist, and then nothing is changed. 404 for an unknown or deleted school.
- A new module is not in any role yet. Select it for the roles, see section 13.

```http
PUT /api/v1/school-modules/1
Content-Type: application/json

{"moduleIds": [1, 4]}
```

`200`:

```json
{"message": "School modules updated successfully."}
```

## 13. Roles

A role is a name with modules. Every school has the role `Super Admin` from the start: the backend makes it
together with the school. It cannot be renamed or made inactive.

| Action | Call | Who |
|---|---|---|
| Roles of a school | `GET /api/v1/school-roles/school/{schoolId}` | Module `ROLE_MANAGEMENT`, or IT admin |
| One role | `GET /api/v1/school-roles/school/{schoolId}/{roleId}` | Module `ROLE_MANAGEMENT`, or IT admin |
| Create a role | `POST /api/v1/school-roles/school/{schoolId}` | Module `ROLE_MANAGEMENT`, or IT admin |
| Update a role | `PUT /api/v1/school-roles/school/{schoolId}/{roleId}` | Module `ROLE_MANAGEMENT`, or IT admin |
| Modules of a role | `GET /api/v1/school-roles/{roleId}/modules` | Module `ROLE_MANAGEMENT`, or IT admin |
| Select the modules of a role | `PUT /api/v1/school-roles/{roleId}/modules` | Module `ROLE_MANAGEMENT`, or IT admin |

### Roles of a school

`GET /api/v1/school-roles/school/{schoolId}`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `SchoolRoleResponse[]`

- Inactive roles are included. They cannot be given to a user.

- `fixedRole` is true for `Super Admin`. Use this to find it, not its name.

```http
GET /api/v1/school-roles/school/1
```

`200`, shortened:

```json
[{"id": 2, "schoolId": 1, "roleName": "Accountant", "status": "ACTIVE", "fixedRole": false, "userCount": 2}]
```

### One role

`GET /api/v1/school-roles/school/{schoolId}/{roleId}`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `SchoolRoleResponse`

```http
GET /api/v1/school-roles/school/1/2
```

`200`:

```json
{"id": 2, "schoolId": 1, "roleName": "Accountant", "status": "ACTIVE", "fixedRole": false, "userCount": 2}
```

### Create a role

`POST /api/v1/school-roles/school/{schoolId}`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateSchoolRoleRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `roleName` | `string` | yes | at most 150 characters; not only spaces |

- The name is unique in the school, not case-sensitive (409). Load the list to get the ID.

```http
POST /api/v1/school-roles/school/1
Content-Type: application/json

{"roleName": "Accountant"}
```

`201`:

```json
{"message": "Role created successfully."}
```

### Update a role

`PUT /api/v1/school-roles/school/{schoolId}/{roleId}`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateSchoolRoleRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `roleName` | `string` | yes | at most 150 characters; not only spaces |
| `status` | `string` | yes | one of ACTIVE, INACTIVE; not only spaces |

- A role that people have cannot be made inactive (409). `userCount` of the role says how many there are,
  also blocked people. An inactive role gives no rights.

```http
PUT /api/v1/school-roles/school/1/2
Content-Type: application/json

{"roleName": "Senior Accountant", "status": "ACTIVE"}
```

`200`:

```json
{"message": "Role updated successfully."}
```

### Modules of a role

`GET /api/v1/school-roles/{roleId}/modules`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `RoleModuleResponse[]`

```http
GET /api/v1/school-roles/2/modules
```

`200`, shortened:

```json
[
  {
    "schoolModuleMappingId": 6, "moduleId": 4, "moduleKey": "FEE_MGMT", "moduleName": "Fee Management"
  }
]
```

### Select the modules of a role

`PUT /api/v1/school-roles/{roleId}/modules`

**Who:** Module `ROLE_MANAGEMENT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateRoleModulesRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `schoolModuleMappingIds` | `number[]` | yes |  |

- Send the **complete** list. A module that is left out is removed, and `[]` removes all.
- The IDs are `id` from `GET /api/v1/school-modules/{schoolId}`.
- The modules of `Super Admin` can only be changed by the IT admin (403).
- It works at once. The people see the new menu after `GET /api/v1/users/me`.

```http
PUT /api/v1/school-roles/2/modules
Content-Type: application/json

{"schoolModuleMappingIds": [6, 10]}
```

`200`:

```json
{"message": "Role permissions updated successfully."}
```

## 14. Academic years, classes and subjects

One row is one class and section: Class 9 A and Class 9 B are two classes with two `classId`s. A subject belongs
to one class and has at most one teacher. `teacher.active: false` means that the person was blocked or deleted: show
that somebody new is needed.

| Action | Call | Who |
|---|---|---|
| Years and classes for the dropdowns | `GET /api/v1/academics/school/{schoolId}/options` | Module `ACADEMIC_MGMT` or `STUDENT_MGMT` or `ATTENDANCE` or `FEE_MGMT`, or IT admin |
| All academic years | `GET /api/v1/academics/school/{schoolId}/years` | Module `ACADEMIC_MGMT`, or IT admin |
| Counts for the cards | `GET /api/v1/academics/school/{schoolId}/summary` | Module `ACADEMIC_MGMT`, or IT admin |
| Classes of a year | `GET /api/v1/academics/school/{schoolId}/classes` | Module `ACADEMIC_MGMT`, or IT admin |
| Create a class or section | `POST /api/v1/academics/school/{schoolId}/classes` | Module `ACADEMIC_MGMT`, or IT admin |
| Update a class | `PUT /api/v1/academics/school/{schoolId}/classes/{classId}` | Module `ACADEMIC_MGMT`, or IT admin |
| Set the class teacher | `PATCH /api/v1/academics/school/{schoolId}/classes/{classId}/class-teacher` | Module `ACADEMIC_MGMT`, or IT admin |
| Subjects of a year | `GET /api/v1/academics/school/{schoolId}/subjects` | Module `ACADEMIC_MGMT`, or IT admin |
| Subjects that I teach | `GET /api/v1/academics/school/{schoolId}/subjects/mine` | Every logged-in user of the school |
| Staff for the teacher dropdown | `GET /api/v1/academics/school/{schoolId}/subjects/teachers` | Module `ACADEMIC_MGMT`, or IT admin |
| Subjects of one teacher | `GET /api/v1/academics/school/{schoolId}/subjects/teachers/{teacherId}` | Module `ACADEMIC_MGMT`, or IT admin |
| Create a subject for one or more classes | `POST /api/v1/academics/school/{schoolId}/subjects` | Module `ACADEMIC_MGMT`, or IT admin |
| Update a subject | `PUT /api/v1/academics/school/{schoolId}/subjects/{subjectId}` | Module `ACADEMIC_MGMT`, or IT admin |
| Set the teacher of a subject | `PATCH /api/v1/academics/school/{schoolId}/subjects/{subjectId}/teacher` | Module `ACADEMIC_MGMT`, or IT admin |

### Years and classes for the dropdowns

`GET /api/v1/academics/school/{schoolId}/options`

**Who:** Module `ACADEMIC_MGMT` or `STUDENT_MGMT` or `ATTENDANCE` or `FEE_MGMT`, or IT admin. **Answer:** `200`, `AcademicOptionsResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- Use this for every year and class dropdown, also in students and fees. Only active classes.
- Take the class as `className` + `sectionName`, and leave the section out when it is null.

```http
GET /api/v1/academics/school/1/options
```

`200`, shortened:

```json
{
  "selectedYearId": 1, "years": [{"id": 1, "yearName": "2026-2027", "status": "CURRENT"}],
  "classes": [{"id": 1, "className": "Class 9", "sectionName": "A"}]
}
```

### All academic years

`GET /api/v1/academics/school/{schoolId}/years`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `AcademicYearResponse[]`

```http
GET /api/v1/academics/school/1/years
```

`200`:

```json
[
  {
    "id": 1, "yearName": "2026-2027", "yearLabel": "2026-2027", "startDate": "2026-06-01",
    "endDate": "2027-05-31", "status": "CURRENT"
  }
]
```

### Counts for the cards

`GET /api/v1/academics/school/{schoolId}/summary`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `AcademicSummaryResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- Class 9 A and B are one class and two sections.

```http
GET /api/v1/academics/school/1/summary
```

`200`:

```json
{
  "academicYearId": 1, "yearName": "2026-2027", "yearStatus": "CURRENT", "classCount": 2,
  "sectionCount": 3, "subjectCount": 2
}
```

### Classes of a year

`GET /api/v1/academics/school/{schoolId}/classes`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `SchoolClassResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- Inactive classes are included.

```http
GET /api/v1/academics/school/1/classes
```

`200`, shortened:

```json
[
  {
    "id": 1, "academicYearId": 1, "className": "Class 9", "sectionName": "A", "room": "Room 91",
    "displayOrder": 9, "sectionCapacity": 40, "status": "ACTIVE",
    "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true}
  }
]
```

### Create a class or section

`POST /api/v1/academics/school/{schoolId}/classes`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateClassRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `academicYearId` | `number` | yes | more than 0 |
| `className` | `string` | yes | at most 100 characters; not only spaces |
| `sectionName` | `string` | no | at most 20 characters |
| `room` | `string` | no | at most 50 characters |
| `displayOrder` | `number` | yes | min 0; max 1000 |
| `sectionCapacity` | `number` | yes | min 1; max 1000 |
| `classTeacherId` | `number` | no | more than 0 |

- One call per section.
- A class has either one row without a section, or a section name in every row (409).
- `displayOrder` puts Class 10 after Class 2.
- The capacity is only shown. The backend does not refuse a student because of it.

```http
POST /api/v1/academics/school/1/classes
Content-Type: application/json

{
  "academicYearId": 1, "className": "Class 9", "sectionName": "A", "room": "Room 91",
  "displayOrder": 9, "sectionCapacity": 40, "classTeacherId": 3
}
```

`201`:

```json
{"message": "Class created successfully."}
```

### Update a class

`PUT /api/v1/academics/school/{schoolId}/classes/{classId}`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateClassRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `className` | `string` | yes | at most 100 characters; not only spaces |
| `sectionName` | `string` | no | at most 20 characters |
| `room` | `string` | no | at most 50 characters |
| `displayOrder` | `number` | yes | min 0; max 1000 |
| `sectionCapacity` | `number` | yes | min 1; max 1000 |
| `classTeacherId` | `number` | no | more than 0 |
| `status` | `AcademicRecordStatus` | yes | one of the values of AcademicRecordStatus |

- **Always send `classTeacherId` and `room`**, otherwise they are removed.
- 409 also when the new room is used by another class at the same time in the timetable.

```http
PUT /api/v1/academics/school/1/classes/2
Content-Type: application/json

{
  "className": "Class 9", "sectionName": "B", "room": "Room 110", "displayOrder": 9,
  "sectionCapacity": 45, "classTeacherId": null, "status": "ACTIVE"
}
```

`200`:

```json
{"message": "Class updated successfully."}
```

### Set the class teacher

`PATCH /api/v1/academics/school/{schoolId}/classes/{classId}/class-teacher`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `AssignTeacherRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `teacherId` | `number` | yes | more than 0 |

- Replaces the current one. To remove the teacher, use the update without `classTeacherId`.

```http
PATCH /api/v1/academics/school/1/classes/2/class-teacher
Content-Type: application/json

{"teacherId": 4}
```

`200`:

```json
{"message": "Class teacher added successfully."}
```

### Subjects of a year

`GET /api/v1/academics/school/{schoolId}/subjects`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `SubjectResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- The subjects of all active classes.

```http
GET /api/v1/academics/school/1/subjects
```

`200`, shortened:

```json
[
  {
    "id": 4, "classId": 1, "className": "Class 9", "sectionName": "A", "subjectName": "English",
    "subjectCode": "ENG-100", "department": null, "status": "ACTIVE",
    "teacher": {"id": 4, "employeeCode": "EMP-103", "firstName": "Neha", "lastName": "Shah", "active": true}
  }
]
```

### Subjects that I teach

`GET /api/v1/academics/school/{schoolId}/subjects/mine`

**Who:** Every logged-in user of the school. **Answer:** `200`, `SubjectResponse[]`

- The current year. No role is needed.

```http
GET /api/v1/academics/school/1/subjects/mine
```

`200`:

```json
[
  {
    "id": 1, "classId": 1, "className": "Class 9", "sectionName": "A", "subjectName": "Mathematics",
    "subjectCode": "MAT-100", "department": "STEM", "status": "ACTIVE",
    "teacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true}
  }
]
```

### Staff for the teacher dropdown

`GET /api/v1/academics/school/{schoolId}/subjects/teachers`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `TeacherOptionResponse[]`

- Everybody who is active, except `NON_TEACHING`. Also for class teachers.

```http
GET /api/v1/academics/school/1/subjects/teachers
```

`200`, shortened:

```json
[{"id": 2, "employeeCode": "EMP-001", "firstName": "Asha", "lastName": "Rao", "department": null}]
```

### Subjects of one teacher

`GET /api/v1/academics/school/{schoolId}/subjects/teachers/{teacherId}`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `SubjectResponse[]`

```http
GET /api/v1/academics/school/1/subjects/teachers/3
```

`200`:

```json
[
  {
    "id": 1, "classId": 1, "className": "Class 9", "sectionName": "A", "subjectName": "Mathematics",
    "subjectCode": "MAT-100", "department": "STEM", "status": "ACTIVE",
    "teacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true}
  }
]
```

### Create a subject for one or more classes

`POST /api/v1/academics/school/{schoolId}/subjects`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateSubjectRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `classIds` | `number[]` | yes | at least 1; at most 100 items |
| `subjectName` | `string` | yes | at most 100 characters; not only spaces |
| `subjectCode` | `string` | yes | at most 30 characters; not only spaces |
| `department` | `string` | no | at most 100 characters |
| `teacherId` | `number` | no | more than 0 |

- Each class gets its own subject. The code is unique in a class (409), and then no class gets it.

```http
POST /api/v1/academics/school/1/subjects
Content-Type: application/json

{
  "classIds": [1, 2], "subjectName": "Mathematics", "subjectCode": "MAT-100", "department": "STEM",
  "teacherId": 3
}
```

`201`:

```json
{"message": "Subject created successfully."}
```

### Update a subject

`PUT /api/v1/academics/school/{schoolId}/subjects/{subjectId}`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateSubjectRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `subjectName` | `string` | yes | at most 100 characters; not only spaces |
| `subjectCode` | `string` | yes | at most 30 characters; not only spaces |
| `department` | `string` | no | at most 100 characters |
| `teacherId` | `number` | no | more than 0 |
| `status` | `AcademicRecordStatus` | yes | one of the values of AcademicRecordStatus |

- Only in this one class. **Always send `teacherId`**, otherwise the teacher is removed.
- `INACTIVE` also removes its lessons from the timetable.
- 409 when the new teacher already teaches another class at that time.

```http
PUT /api/v1/academics/school/1/subjects/2
Content-Type: application/json

{
  "subjectName": "Mathematics", "subjectCode": "MAT-100", "department": "STEM", "teacherId": 4,
  "status": "ACTIVE"
}
```

`200`:

```json
{"message": "Subject updated successfully."}
```

### Set the teacher of a subject

`PATCH /api/v1/academics/school/{schoolId}/subjects/{subjectId}/teacher`

**Who:** Module `ACADEMIC_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `AssignTeacherRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `teacherId` | `number` | yes | more than 0 |

```http
PATCH /api/v1/academics/school/1/subjects/4/teacher
Content-Type: application/json

{"teacherId": 4}
```

`200`:

```json
{"message": "Teacher added to the subject successfully."}
```

## 15. Students

`lastName`, `mobile` and `email` of a student can be empty. The contact is the primary guardian.

| Action | Call | Who |
|---|---|---|
| Students of a school | `GET /api/v1/students/school/{schoolId}` | Module `STUDENT_MGMT`, or IT admin |
| One student | `GET /api/v1/students/school/{schoolId}/{studentId}` | Module `STUDENT_MGMT`, or IT admin |
| Register a student | `POST /api/v1/students/school/{schoolId}` | Module `STUDENT_MGMT`, or IT admin |
| Update a student | `PUT /api/v1/students/school/{schoolId}/{studentId}` | Module `STUDENT_MGMT`, or IT admin |
| Change the status of a student | `PATCH /api/v1/students/school/{schoolId}/{studentId}/status` | Module `STUDENT_MGMT`, or IT admin |

### Students of a school

`GET /api/v1/students/school/{schoolId}`

**Who:** Module `STUDENT_MGMT`, or IT admin. **Answer:** `200`, `Page<StudentSummaryResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | see below | min 1 |
| `classId` | `number` | all classes | min 1 |
| `status` | `StudentStatus` | all |  |
| `search` | `string` | no search | at most 100 characters |
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- `search` looks in the name and the admission number.
- Without `yearId`: all students, with their class in the current year. Class fields are null for a student without one.
- With `yearId`: only the students of that year. Send it together with a `classId` of another year.

```http
GET /api/v1/students/school/1?classId=1&status=ACTIVE&search=asha&page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 1, "admissionNumber": "ADM-001", "admissionDate": "2026-06-01", "firstName": "Asha",
      "middleName": "Suresh", "lastName": "Patil", "gender": "FEMALE", "status": "ACTIVE",
      "academicYearId": 1, "classId": 1, "className": "Class 9", "sectionName": "A", "rollNumber": "1",
      "guardianName": "Suresh Patil", "guardianMobile": "0000000005"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

### One student

`GET /api/v1/students/school/{schoolId}/{studentId}`

**Who:** Module `STUDENT_MGMT`, or IT admin. **Answer:** `200`, `StudentDetailsResponse`

- `academicMappings` has every year, the newest first. The primary guardian is the first one.

```http
GET /api/v1/students/school/1/1
```

`200`:

```json
{
  "id": 1, "schoolId": 1, "admissionNumber": "ADM-001", "admissionDate": "2026-06-01",
  "firstName": "Asha", "middleName": "Suresh", "lastName": "Patil", "gender": "FEMALE",
  "dateOfBirth": "2012-06-12", "bloodGroup": "B_POSITIVE", "mobile": null, "email": null,
  "address": "12 MG Road, Pune", "previousSchoolName": "Sunrise School", "status": "ACTIVE",
  "createdAt": "2026-12-28T22:46:32.237801", "updatedAt": "2026-12-28T22:46:32.237801",
  "guardians": [
    {
      "id": 1, "guardianName": "Suresh Patil", "relationship": "FATHER", "mobile": "0000000005",
      "email": "suresh@example.com", "occupation": "Engineer", "isPrimaryContact": true
    }
  ],
  "academicMappings": [
    {
      "academicYearId": 1, "yearName": "2026-2027", "yearStatus": "CURRENT", "classId": 1,
      "className": "Class 9", "sectionName": "A", "rollNumber": "1", "status": "ACTIVE"
    }
  ]
}
```

### Register a student

`POST /api/v1/students/school/{schoolId}`

**Who:** Module `STUDENT_MGMT`, or IT admin. **Answer:** `201`, `StudentRegistrationResponse`

Body: `StudentRegistrationRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `admissionNumber` | `string` | yes | at most 50 characters; not only spaces |
| `admissionDate` | `DateText` | yes |  |
| `firstName` | `string` | yes | at most 100 characters; not only spaces |
| `middleName` | `string` | no | at most 100 characters |
| `lastName` | `string` | no | at most 100 characters |
| `gender` | `Gender` | yes | one of the values of Gender |
| `dateOfBirth` | `DateText` | yes | before today |
| `bloodGroup` | `BloodGroup` | no | one of the values of BloodGroup |
| `mobile` | `string` | no | phone: digits, spaces, `+ - ( )`, 7 to 20 characters |
| `email` | `string` | no | email; at most 150 characters |
| `address` | `string` | no | at most 500 characters |
| `previousSchoolName` | `string` | no | at most 200 characters |
| `guardians` | `GuardianRequest[]` | yes | at least 1; at most 5 items |
| `academicMapping` | `StudentAcademicMappingRequest` | yes |  |

`GuardianRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `id` | `number` | no | more than 0 |
| `guardianName` | `string` | yes | at most 150 characters; not only spaces |
| `relationship` | `GuardianRelationship` | yes | one of the values of GuardianRelationship |
| `mobile` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 20 characters; not only spaces |
| `email` | `string` | no | email; at most 150 characters |
| `occupation` | `string` | no | at most 100 characters |
| `isPrimaryContact` | `boolean` | no |  |

`StudentAcademicMappingRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `academicYearId` | `number` | yes | more than 0 |
| `classId` | `number` | yes | more than 0 |
| `rollNumber` | `string` | no | at most 20 characters |

Checks over several fields. The name is the key in `errors`:

- `genderSelected`: Gender must be MALE, FEMALE or OTHER.
- `validAdmissionDate`: Admission date must be after the date of birth.
- `onePrimaryContact`: Exactly one guardian must be the primary contact.

- 1 to 5 guardians, and exactly one with `isPrimaryContact: true`.
- 409: the admission number is used in this school, or the roll number in this class.
- No fees are charged. Offer the fee assignment as the next step.

```http
POST /api/v1/students/school/1
Content-Type: application/json

{
  "admissionNumber": "ADM-001", "admissionDate": "2026-06-01", "firstName": "Asha",
  "middleName": "Suresh", "lastName": "Patil", "gender": "FEMALE", "dateOfBirth": "2012-06-12",
  "bloodGroup": "B_POSITIVE", "mobile": null, "email": null, "address": "12 MG Road, Pune",
  "previousSchoolName": "Sunrise School",
  "guardians": [
    {
      "guardianName": "Suresh Patil", "relationship": "FATHER", "mobile": "0000000005",
      "email": "suresh@example.com", "occupation": "Engineer", "isPrimaryContact": true
    }
  ],
  "academicMapping": {"academicYearId": 1, "classId": 1, "rollNumber": "1"}
}
```

`201`:

```json
{"id": 1, "admissionNumber": "ADM-001", "message": "Student registered successfully."}
```

### Update a student

`PUT /api/v1/students/school/{schoolId}/{studentId}`

**Who:** Module `STUDENT_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `StudentUpdateRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `admissionNumber` | `string` | yes | at most 50 characters; not only spaces |
| `admissionDate` | `DateText` | yes |  |
| `firstName` | `string` | yes | at most 100 characters; not only spaces |
| `middleName` | `string` | no | at most 100 characters |
| `lastName` | `string` | no | at most 100 characters |
| `gender` | `Gender` | yes | one of the values of Gender |
| `dateOfBirth` | `DateText` | yes | before today |
| `bloodGroup` | `BloodGroup` | no | one of the values of BloodGroup |
| `mobile` | `string` | no | phone: digits, spaces, `+ - ( )`, 7 to 20 characters |
| `email` | `string` | no | email; at most 150 characters |
| `address` | `string` | no | at most 500 characters |
| `previousSchoolName` | `string` | no | at most 200 characters |
| `guardians` | `GuardianRequest[]` | no | 1 to 5 items |
| `academicMapping` | `StudentAcademicMappingRequest` | no |  |

`GuardianRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `id` | `number` | no | more than 0 |
| `guardianName` | `string` | yes | at most 150 characters; not only spaces |
| `relationship` | `GuardianRelationship` | yes | one of the values of GuardianRelationship |
| `mobile` | `string` | yes | phone: digits, spaces, `+ - ( )`, 7 to 20 characters; not only spaces |
| `email` | `string` | no | email; at most 150 characters |
| `occupation` | `string` | no | at most 100 characters |
| `isPrimaryContact` | `boolean` | no |  |

`StudentAcademicMappingRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `academicYearId` | `number` | yes | more than 0 |
| `classId` | `number` | yes | more than 0 |
| `rollNumber` | `string` | no | at most 20 characters |

Checks over several fields. The name is the key in `errors`:

- `eachGuardianOnce`: The same guardian is in the list twice.
- `genderSelected`: Gender must be MALE, FEMALE or OTHER.
- `validAdmissionDate`: Admission date must be after the date of birth.
- `onePrimaryContact`: Exactly one guardian must be the primary contact.

- Replaces the details. `guardians` and `academicMapping` stay when they are left out.
- **Guardians are the full list:** with `id` it is changed, without `id` it is new, and who is missing is removed.
- `academicMapping` changes the class of that year, or adds the student to another year. Leave it out for an archived year.

```http
PUT /api/v1/students/school/1/1
Content-Type: application/json

{
  "admissionNumber": "ADM-001", "admissionDate": "2026-06-01", "firstName": "Asha",
  "middleName": "Suresh", "lastName": "Patil", "gender": "FEMALE", "dateOfBirth": "2012-06-12",
  "bloodGroup": "B_POSITIVE", "mobile": null, "email": null, "address": "12 MG Road, Pune",
  "previousSchoolName": "Sunrise School",
  "guardians": [
    {
      "id": 1, "guardianName": "Suresh Patil", "relationship": "FATHER", "mobile": "0000000005",
      "email": "suresh@example.com", "occupation": "Engineer", "isPrimaryContact": true
    },
    {
      "guardianName": "Meena Patil", "relationship": "MOTHER", "mobile": "0000000006",
      "isPrimaryContact": false
    }
  ],
  "academicMapping": {"academicYearId": 1, "classId": 1, "rollNumber": "1"}
}
```

`200`:

```json
{"message": "Student updated successfully."}
```

### Change the status of a student

`PATCH /api/v1/students/school/{schoolId}/{studentId}/status`

**Who:** Module `STUDENT_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `StudentStatusRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `status` | `StudentStatus` | yes | one of the values of StudentStatus |

- Only `ACTIVE` students appear in attendance, new fees and exams. Every status can be changed back.

```http
PATCH /api/v1/students/school/1/3/status
Content-Type: application/json

{"status": "INACTIVE"}
```

`200`:

```json
{"message": "Student status updated successfully."}
```

## 16. Student attendance

Only the class teacher can use it, not even the Super Admin. The classes come from `classTeacherOf` in
`GET /api/v1/users/me`. The URL has no school.

| Action | Call | Who |
|---|---|---|
| My class on one day | `GET /api/v1/attendance/classes/{classId}/students` | Only the class teacher of this class. The school needs `ATTENDANCE` |
| Save the attendance of a day | `PUT /api/v1/attendance/classes/{classId}` | Only the class teacher of this class. The school needs `ATTENDANCE` |

### My class on one day

`GET /api/v1/attendance/classes/{classId}/students`

**Who:** Only the class teacher of this class. The school needs `ATTENDANCE`. **Answer:** `200`, `ClassStudentsResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `date` | `DateText` | today |  |

- `status` is null when nobody was marked yet. Preselect `PRESENT` then.
- `dayOff` has the name of the holiday or `Weekly off`. Show it and hide the save button.

```http
GET /api/v1/attendance/classes/1/students?date=2026-12-28
```

`200`, shortened:

```json
{
  "classDetails": {
    "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
    "yearName": "2026-2027"
  },
  "date": "2026-12-28", "dayOff": null, "attendanceSubmitted": true,
  "students": [{"studentId": 1, "rollNumber": "1", "studentName": "Asha Suresh Patil", "status": "PRESENT"}]
}
```

### Save the attendance of a day

`PUT /api/v1/attendance/classes/{classId}`

**Who:** Only the class teacher of this class. The school needs `ATTENDANCE`. **Answer:** `200`, `SubmitClassAttendanceResponse`

Body: `SubmitClassAttendanceRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `date` | `DateText` | yes |  |
| `presentStudentIds` | `number[]` | yes | at most 1000 items |
| `absentStudentIds` | `number[]` | yes | at most 1000 items |

Checks over several fields. The name is the key in `errors`:

- `everyStudentOnce`: A student cannot be both present and absent.

- **Every student of the list must be in one of the two lists.** If somebody is missing: 409, load the list again.
- The same day again corrects it.
- Not for a future day, or outside the academic year (400).

```http
PUT /api/v1/attendance/classes/1
Content-Type: application/json

{"date": "2026-12-28", "presentStudentIds": [1], "absentStudentIds": [2]}
```

`200`:

```json
{
  "message": "Attendance saved successfully.", "classId": 1, "date": "2026-12-28", "presentCount": 1,
  "absentCount": 1
}
```

## 17. Fees

Type (Tuition) → structure (the fees of one class) → assignment (the students owe it) → payment.

- `YEARLY` is charged once a year. `SEMESTER` is only for colleges with two semesters.
- Amounts are JSON numbers. Add them up in paise (whole numbers), not as decimals.

| Action | Call | Who |
|---|---|---|
| Fee types | `GET /api/v1/fees/school/{schoolId}/types` | Module `FEE_MGMT`, or IT admin |
| Create a fee type | `POST /api/v1/fees/school/{schoolId}/types` | Module `FEE_MGMT`, or IT admin |
| Update a fee type | `PUT /api/v1/fees/school/{schoolId}/types/{typeId}` | Module `FEE_MGMT`, or IT admin |
| Fee structures of all classes | `GET /api/v1/fees/school/{schoolId}/structures` | Module `FEE_MGMT`, or IT admin |
| Create a structure for one or more classes | `POST /api/v1/fees/school/{schoolId}/structures` | Module `FEE_MGMT`, or IT admin |
| Update a structure | `PUT /api/v1/fees/school/{schoolId}/structures/{structureId}` | Module `FEE_MGMT`, or IT admin |
| Students who can get a structure | `GET /api/v1/fees/school/{schoolId}/structures/{structureId}/students` | Module `FEE_MGMT`, or IT admin |
| Assign a structure to students | `POST /api/v1/fees/school/{schoolId}/assignments` | Module `FEE_MGMT`, or IT admin |
| Dues of all students | `GET /api/v1/fees/school/{schoolId}/students` | Module `FEE_MGMT`, or IT admin |
| Fee account of one student | `GET /api/v1/fees/school/{schoolId}/students/{studentId}` | Module `FEE_MGMT`, or IT admin |
| Change or cancel one fee of a student | `PUT /api/v1/fees/school/{schoolId}/student-fees/{studentFeeId}` | Module `FEE_MGMT`, or IT admin |
| Record a payment | `POST /api/v1/fees/school/{schoolId}/payments` | Module `FEE_MGMT`, or IT admin |
| Receipts | `GET /api/v1/fees/school/{schoolId}/payments` | Module `FEE_MGMT`, or IT admin |

### Fee types

`GET /api/v1/fees/school/{schoolId}/types`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `FeeTypeResponse[]`

```http
GET /api/v1/fees/school/1/types
```

`200`, shortened:

```json
[{"id": 2, "feeName": "Books", "chargeFrequency": "YEARLY", "status": "ACTIVE"}]
```

### Create a fee type

`POST /api/v1/fees/school/{schoolId}/types`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateFeeTypeRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `feeName` | `string` | yes | at most 100 characters; not only spaces |
| `chargeFrequency` | `ChargeFrequency` | yes | one of the values of ChargeFrequency |

```http
POST /api/v1/fees/school/1/types
Content-Type: application/json

{"feeName": "Tuition fee", "chargeFrequency": "YEARLY"}
```

`201`:

```json
{"message": "Fee created successfully."}
```

### Update a fee type

`PUT /api/v1/fees/school/{schoolId}/types/{typeId}`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateFeeTypeRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `feeName` | `string` | yes | at most 100 characters; not only spaces |
| `chargeFrequency` | `ChargeFrequency` | yes | one of the values of ChargeFrequency |
| `status` | `FeeRecordStatus` | yes | one of the values of FeeRecordStatus |

- 409: it is used in a structure and cannot become inactive, or it was charged and the frequency cannot change.

```http
PUT /api/v1/fees/school/1/types/2
Content-Type: application/json

{"feeName": "Books and stationery", "chargeFrequency": "YEARLY", "status": "ACTIVE"}
```

`200`:

```json
{"message": "Fee updated successfully."}
```

### Fee structures of all classes

`GET /api/v1/fees/school/{schoolId}/structures`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `ClassFeeStructuresResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- Every active class is there. `structures` is empty when nothing was set.

```http
GET /api/v1/fees/school/1/structures
```

`200`, shortened:

```json
[
  {
    "classId": 1, "className": "Class 9", "sectionName": "A",
    "structures": [
      {
        "id": 1, "structureName": "Class 9 fees", "status": "ACTIVE", "totalAmount": 37000.0,
        "fees": [
          {
            "feeTypeId": 1, "feeName": "Tuition fee", "chargeFrequency": "YEARLY", "amount": 32000.0,
            "dueDate": "2027-01-27"
          }
        ]
      }
    ]
  }
]
```

### Create a structure for one or more classes

`POST /api/v1/fees/school/{schoolId}/structures`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateFeeStructureRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `classIds` | `number[]` | yes | at least 1; at most 100 items |
| `structureName` | `string` | yes | at most 100 characters; not only spaces |
| `fees` | `FeeAmountRequest[]` | yes | at least 1; at most 50 items |

`FeeAmountRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `feeTypeId` | `number` | yes | more than 0 |
| `amount` | `number` | yes | more than 0; at most 2 decimals, 8 digits before them |
| `dueDate` | `DateText` | yes |  |

- Each class gets its own copy. For an optional fee, such as the bus, make a second structure.
- Each fee type only once (400).

```http
POST /api/v1/fees/school/1/structures
Content-Type: application/json

{
  "classIds": [1, 2], "structureName": "Class 9 fees",
  "fees": [
    {"feeTypeId": 1, "amount": 32000, "dueDate": "2027-01-27"},
    {"feeTypeId": 2, "amount": 5000, "dueDate": "2027-01-27"}
  ]
}
```

`201`:

```json
{"message": "Fee structure created successfully."}
```

### Update a structure

`PUT /api/v1/fees/school/{schoolId}/structures/{structureId}`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateFeeStructureRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `structureName` | `string` | yes | at most 100 characters; not only spaces |
| `status` | `FeeRecordStatus` | yes | one of the values of FeeRecordStatus |
| `fees` | `FeeAmountRequest[]` | yes | at least 1; at most 50 items |
| `updateUnpaid` | `boolean` | no |  |

`FeeAmountRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `feeTypeId` | `number` | yes | more than 0 |
| `amount` | `number` | yes | more than 0; at most 2 decimals, 8 digits before them |
| `dueDate` | `DateText` | yes |  |

- `fees` is the full list. A fee that is left out is taken out.
- Students who were charged keep their amounts. With `updateUnpaid: true`, those who paid nothing get the new ones. Make this a checkbox.

```http
PUT /api/v1/fees/school/1/structures/1
Content-Type: application/json

{
  "structureName": "Class 9 fees", "status": "ACTIVE",
  "fees": [
    {"feeTypeId": 1, "amount": 32000, "dueDate": "2027-01-27"},
    {"feeTypeId": 2, "amount": 5000, "dueDate": "2027-01-27"}
  ],
  "updateUnpaid": false
}
```

`200`:

```json
{"message": "Fee structure updated successfully."}
```

### Students who can get a structure

`GET /api/v1/fees/school/{schoolId}/structures/{structureId}/students`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `EligibleStudentResponse[]`

- For the checkboxes. Not in pages, so "select all" is really all.
- `PARTLY_ASSIGNED`: a fee was added to the structure later.

```http
GET /api/v1/fees/school/1/structures/1/students
```

`200`, shortened:

```json
[
  {
    "studentId": 1, "admissionNumber": "ADM-001", "firstName": "Asha", "middleName": "Suresh",
    "lastName": "Patil", "sectionName": "A", "rollNumber": "1", "assignmentStatus": "NOT_ASSIGNED"
  }
]
```

### Assign a structure to students

`POST /api/v1/fees/school/{schoolId}/assignments`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `FeeAssignmentResponse`

Body: `FeeAssignmentRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentIds` | `number[]` | yes | at least 1; at most 2000 items |
| `academicYearId` | `number` | yes | more than 0 |
| `feeStructureId` | `number` | yes | more than 0 |

- Sending it twice charges nobody twice.
- `successfullyAssigned` and `alreadyAssigned` are numbers of students. Show both.

```http
POST /api/v1/fees/school/1/assignments
Content-Type: application/json

{"studentIds": [1, 2], "academicYearId": 1, "feeStructureId": 1}
```

`200`:

```json
{
  "totalSelected": 2, "successfullyAssigned": 2, "alreadyAssigned": 0,
  "message": "Fees assigned successfully."
}
```

### Dues of all students

`GET /api/v1/fees/school/{schoolId}/students`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `Page<StudentDuesResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |
| `classId` | `number` | all classes | min 1 |
| `status` | `StudentStatus` | all |  |
| `search` | `string` | no search | at most 100 characters |
| `onlyDue` | `boolean` | `false` |  |
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- `previousDues` are unpaid fees of earlier years. They are **not** in `dueAmount` here.

```http
GET /api/v1/fees/school/1/students?onlyDue=true&page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "studentId": 2, "admissionNumber": "ADM-002", "firstName": "Rohan", "middleName": null,
      "lastName": "Jadhav", "status": "ACTIVE", "classId": 1, "className": "Class 9",
      "sectionName": "A", "totalAmount": 37000.0, "paidAmount": 0.0, "dueAmount": 37000.0,
      "previousDues": 0.0
    }
  ],
  "number": 0, "size": 20, "totalElements": 2, "totalPages": 1
}
```

### Fee account of one student

`GET /api/v1/fees/school/{schoolId}/students/{studentId}`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `StudentFeeAccountResponse`

- Here the totals are of all years, and `previousDues` **is** a part of `dueAmount`.
- `fees[].id` is the `studentFeeId` for a payment. Offer only `ACTIVE` fees with `dueAmount` above 0.

```http
GET /api/v1/fees/school/1/students/1
```

`200`, shortened:

```json
{
  "studentId": 1, "admissionNumber": "ADM-001", "firstName": "Asha", "middleName": "Suresh",
  "lastName": "Patil", "totalAmount": 35000.0, "paidAmount": 22500.5, "dueAmount": 12499.5,
  "previousDues": 0,
  "fees": [
    {
      "id": 1, "academicYearId": 1, "yearName": "2026-2027", "chargePeriod": "2026-2027",
      "feeStructureId": 1, "feeTypeId": 1, "feeName": "Tuition fee", "structureAmount": 32000.0,
      "amount": 30000.0, "paidAmount": 20000.0, "dueAmount": 10000.0, "dueDate": "2027-01-27",
      "note": "Sibling concession", "status": "ACTIVE"
    }
  ],
  "payments": [
    {
      "id": 2, "receiptNumber": 1, "studentFeeId": 2, "feeName": "Books and stationery",
      "chargePeriod": "2026-2027", "academicYearId": 1, "yearName": "2026-2027", "amount": 2500.5,
      "paymentDate": "2026-12-28", "paymentMode": "UPI", "referenceNumber": "417205993821"
    }
  ]
}
```

### Change or cancel one fee of a student

`PUT /api/v1/fees/school/{schoolId}/student-fees/{studentFeeId}`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateStudentFeeRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `amount` | `number` | yes | 0 or more; at most 2 decimals, 8 digits before them |
| `dueDate` | `DateText` | yes |  |
| `status` | `StudentFeeStatus` | yes | one of the values of StudentFeeStatus |
| `note` | `string` | no | at most 300 characters |

- For a concession. `note` is required when the amount is not that of the structure, or with `CANCELLED` (400).
- 409: less than what was paid, or a cancelled fee with payments.

```http
PUT /api/v1/fees/school/1/student-fees/1
Content-Type: application/json

{"amount": 30000, "dueDate": "2027-01-27", "status": "ACTIVE", "note": "Sibling concession"}
```

`200`:

```json
{"message": "Student fee updated successfully."}
```

### Record a payment

`POST /api/v1/fees/school/{schoolId}/payments`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `201`, `CreateFeePaymentResponse`

Body: `CreateFeePaymentRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentId` | `number` | yes | more than 0 |
| `paymentDate` | `DateText` | yes | not in the future |
| `paymentMode` | `PaymentMode` | yes | one of the values of PaymentMode |
| `referenceNumber` | `string` | no | at most 100 characters |
| `items` | `FeePaymentItemRequest[]` | yes | at least 1; at most 50 items |

`FeePaymentItemRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentFeeId` | `number` | yes | more than 0 |
| `amount` | `number` | yes | more than 0; at most 2 decimals, 8 digits before them |

- One receipt for several fees of **one** student.
- Check in the UI: each amount is at most the `dueAmount` of the fee. Otherwise 409, and nothing is saved.
- A payment cannot be changed later. Show a summary before saving.

```http
POST /api/v1/fees/school/1/payments
Content-Type: application/json

{
  "studentId": 1, "paymentDate": "2026-12-28", "paymentMode": "UPI", "referenceNumber": "417205993821",
  "items": [{"studentFeeId": 1, "amount": 20000}, {"studentFeeId": 2, "amount": 2500.5}]
}
```

`201`:

```json
{"receiptNumber": 1, "amount": 22500.5, "message": "Payment recorded successfully."}
```

### Receipts

`GET /api/v1/fees/school/{schoolId}/payments`

**Who:** Module `FEE_MGMT`, or IT admin. **Answer:** `200`, `Page<FeeReceiptResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `studentId` | `number` | all students | min 1 |
| `fromDate` | `DateText` | no limit |  |
| `toDate` | `DateText` | no limit |  |
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- One row per receipt, the newest first.

```http
GET /api/v1/fees/school/1/payments?studentId=1&page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "receiptNumber": 1, "studentId": 1, "admissionNumber": "ADM-001", "firstName": "Asha",
      "middleName": "Suresh", "lastName": "Patil", "amount": 22500.5,
      "feeNames": "Books and stationery, Tuition fee", "paymentDate": "2026-12-28",
      "paymentMode": "UPI", "referenceNumber": "417205993821"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

## 18. HR: leave and staff attendance

Everybody with the module `HRMS` is HR. An employee needs no role for the `/me` calls.

```
needsHrApproval false:  PENDING_MANAGER → APPROVED
needsHrApproval true:   PENDING_MANAGER → PENDING_HR → APPROVED
```

Every step can end in `REJECTED`, and `CANCELLED` is possible as well. Without an active manager a leave starts
with `PENDING_HR`. Nobody decides their own leave.

| Action | Call | Who |
|---|---|---|
| My leave balance | `GET /api/v1/hrms/me/leave-balance` | Every employee. Not the IT admin. The school needs `HRMS` |
| My leaves | `GET /api/v1/hrms/me/leaves` | Every employee. Not the IT admin. The school needs `HRMS` |
| Apply for leave | `POST /api/v1/hrms/me/leaves` | Every employee. Not the IT admin. The school needs `HRMS` |
| Cancel a leave | `PATCH /api/v1/hrms/leaves/{leaveId}/cancel` | The employee, module `HRMS`, or IT admin. The school needs `HRMS` |
| Leaves that wait for me | `GET /api/v1/hrms/approvals` | Every employee, useful for managers and HR. Not the IT admin. The school needs `HRMS` |
| Approve or reject | `PATCH /api/v1/hrms/leaves/{leaveId}/decision` | The reporting manager, module `HRMS`, or IT admin. The school needs `HRMS` |
| All leaves, for HR | `GET /api/v1/hrms/school/{schoolId}/leaves` | Module `HRMS`, or IT admin |
| Apply for an employee | `POST /api/v1/hrms/school/{schoolId}/leaves` | Module `HRMS`, or IT admin |
| Balances of all employees | `GET /api/v1/hrms/school/{schoolId}/leave-balances` | Module `HRMS`, or IT admin |
| Leave types | `GET /api/v1/hrms/school/{schoolId}/leave-types` | Module `HRMS`, or IT admin |
| Create a leave type | `POST /api/v1/hrms/school/{schoolId}/leave-types` | Module `HRMS`, or IT admin |
| Update a leave type | `PUT /api/v1/hrms/school/{schoolId}/leave-types/{typeId}` | Module `HRMS`, or IT admin |
| Holidays | `GET /api/v1/hrms/school/{schoolId}/holidays` | Every employee, IT admin. The school needs `HRMS` |
| Add holidays | `POST /api/v1/hrms/school/{schoolId}/holidays` | Module `HRMS`, or IT admin |
| Remove one holiday | `DELETE /api/v1/hrms/school/{schoolId}/holidays/{holidayId}` | Module `HRMS`, or IT admin |
| HR settings | `GET /api/v1/hrms/school/{schoolId}/settings` | Module `HRMS`, or IT admin |
| Save the HR settings | `PUT /api/v1/hrms/school/{schoolId}/settings` | Module `HRMS`, or IT admin |
| Staff attendance of a day | `GET /api/v1/hrms/school/{schoolId}/attendance` | Module `HRMS`, or IT admin |
| Save the staff attendance | `PUT /api/v1/hrms/school/{schoolId}/attendance` | Module `HRMS`, or IT admin |
| Report of a month | `GET /api/v1/hrms/school/{schoolId}/attendance/report` | Module `HRMS`, or IT admin |
| My attendance of a month | `GET /api/v1/hrms/me/attendance` | Every employee. Not the IT admin. The school needs `HRMS` |

### My leave balance

`GET /api/v1/hrms/me/leave-balance`

**Who:** Every employee. Not the IT admin. The school needs `HRMS`. **Answer:** `200`, `MyLeaveBalanceResponse`

- `daysPerYear` and `availableDays` are null when there is no limit.
- This is also the dropdown of the leave types: an employee cannot call the list of HR.
- `leaveYearStart` is null when HR has not set up any leave type.

```http
GET /api/v1/hrms/me/leave-balance
```

`200`, shortened:

```json
{
  "leaveYearStart": "2026-04-01", "leaveYearEnd": "2027-03-31",
  "balances": [
    {
      "leaveTypeId": 1, "leaveType": "Casual", "longLeave": false, "paid": true, "daysPerYear": 10.0,
      "approvedDays": 1.0, "pendingDays": 0.0, "availableDays": 9.0
    }
  ]
}
```

### My leaves

`GET /api/v1/hrms/me/leaves`

**Who:** Every employee. Not the IT admin. The school needs `HRMS`. **Answer:** `200`, `Page<LeaveRequestResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

```http
GET /api/v1/hrms/me/leaves?page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 1, "userId": 3, "employeeCode": "EMP-102", "employeeName": "Ravi Kumar", "leaveTypeId": 1,
      "leaveType": "Casual", "startDate": "2027-01-07", "endDate": "2027-01-07", "halfDay": false,
      "days": 1.0, "reason": "Family function", "needsHrApproval": false, "status": "APPROVED",
      "managerName": "Asha Rao", "decidedByName": "Asha Rao",
      "decidedAt": "2026-12-28T22:46:33.253734", "decisionNote": null,
      "appliedAt": "2026-12-28T22:46:33.181287"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

### Apply for leave

`POST /api/v1/hrms/me/leaves`

**Who:** Every employee. Not the IT admin. The school needs `HRMS`. **Answer:** `201`, `AppliedLeaveResponse`

Body: `ApplyLeaveRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `userId` | `number` | no | more than 0 |
| `leaveTypeId` | `number` | yes | more than 0 |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | yes |  |
| `halfDay` | `boolean` | no |  |
| `reason` | `string` | yes | at most 500 characters; not only spaces |

Checks over several fields. The name is the key in `errors`:

- `validPeriod`: The end date must be on or after the start date, within one year.
- `validHalfDay`: A half day must start and end on the same date.

- `userId` is ignored here.
- The backend counts the `days` without weekly offs and holidays, except for a long leave. Show `days` of the answer.
- At most 30 days back and 1 year ahead. Not over the end of the leave year, except for a long leave.
- 409: not enough days, another leave on these dates, or already marked present.

```http
POST /api/v1/hrms/me/leaves
Content-Type: application/json

{
  "leaveTypeId": 1, "startDate": "2027-01-07", "endDate": "2027-01-07", "halfDay": false,
  "reason": "Family function"
}
```

`201`:

```json
{
  "id": 1, "userId": 3, "leaveType": "Casual", "startDate": "2027-01-07", "endDate": "2027-01-07",
  "halfDay": false, "days": 1, "status": "PENDING_MANAGER"
}
```

### Cancel a leave

`PATCH /api/v1/hrms/leaves/{leaveId}/cancel`

**Who:** The employee, module `HRMS`, or IT admin. The school needs `HRMS`. **Answer:** `200`, `LeaveStatusResponse`

- No body. An employee can cancel until an approved leave starts. After that only HR can (409).

```http
PATCH /api/v1/hrms/leaves/2/cancel
```

`200`:

```json
{"id": 2, "status": "CANCELLED", "message": "Leave cancelled."}
```

### Leaves that wait for me

`GET /api/v1/hrms/approvals`

**Who:** Every employee, useful for managers and HR. Not the IT admin. The school needs `HRMS`. **Answer:** `200`, `Page<LeaveRequestResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- The oldest first. The number for a badge is `totalElements`.

```http
GET /api/v1/hrms/approvals?page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 1, "userId": 3, "employeeCode": "EMP-102", "employeeName": "Ravi Kumar", "leaveTypeId": 1,
      "leaveType": "Casual", "startDate": "2027-01-07", "endDate": "2027-01-07", "halfDay": false,
      "days": 1.0, "reason": "Family function", "needsHrApproval": false, "status": "PENDING_MANAGER",
      "managerName": "Asha Rao", "decidedByName": null, "decidedAt": null, "decisionNote": null,
      "appliedAt": "2026-12-28T22:46:33.181287"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

### Approve or reject

`PATCH /api/v1/hrms/leaves/{leaveId}/decision`

**Who:** The reporting manager, module `HRMS`, or IT admin. The school needs `HRMS`. **Answer:** `200`, `LeaveStatusResponse`

Body: `LeaveDecisionRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `decision` | `LeaveDecision` | yes | one of the values of LeaveDecision |
| `note` | `string` | no | at most 500 characters |

Checks over several fields. The name is the key in `errors`:

- `noteGiven`: Please enter a note to reject the leave.

- `note` is required for `REJECTED`.
- The new status can be `PENDING_HR`: then HR must approve too. Show `message`.
- 403 when it is the turn of somebody else.

```http
PATCH /api/v1/hrms/leaves/1/decision
Content-Type: application/json

{"decision": "APPROVED", "note": null}
```

`200`:

```json
{"id": 1, "status": "APPROVED", "message": "Leave approved."}
```

### All leaves, for HR

`GET /api/v1/hrms/school/{schoolId}/leaves`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Page<LeaveRequestResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `status` | `LeaveStatus[]` | all |  |
| `userId` | `number` | all employees | min 1 |
| `from` | `DateText` | no limit |  |
| `to` | `DateText` | no limit |  |
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

- Several values: `status=PENDING_MANAGER,PENDING_HR`.

```http
GET /api/v1/hrms/school/1/leaves?status=PENDING_MANAGER,PENDING_HR&page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "id": 2, "userId": 3, "employeeCode": "EMP-102", "employeeName": "Ravi Kumar", "leaveTypeId": 1,
      "leaveType": "Casual", "startDate": "2027-01-18", "endDate": "2027-01-18", "halfDay": true,
      "days": 0.5, "reason": "Doctor", "needsHrApproval": false, "status": "PENDING_MANAGER",
      "managerName": "Asha Rao", "decidedByName": null, "decidedAt": null, "decisionNote": null,
      "appliedAt": "2026-12-28T22:46:33.336662"
    }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

### Apply for an employee

`POST /api/v1/hrms/school/{schoolId}/leaves`

**Who:** Module `HRMS`, or IT admin. **Answer:** `201`, `AppliedLeaveResponse`

Body: `ApplyLeaveRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `userId` | `number` | no | more than 0 |
| `leaveTypeId` | `number` | yes | more than 0 |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | yes |  |
| `halfDay` | `boolean` | no |  |
| `reason` | `string` | yes | at most 500 characters; not only spaces |

Checks over several fields. The name is the key in `errors`:

- `validPeriod`: The end date must be on or after the start date, within one year.
- `validHalfDay`: A half day must start and end on the same date.

- The same as for yourself, but `userId` is required. The normal approval follows.

```http
POST /api/v1/hrms/school/1/leaves
Content-Type: application/json

{
  "userId": 3, "leaveTypeId": 1, "startDate": "2027-01-18", "endDate": "2027-01-18", "halfDay": true,
  "reason": "Doctor"
}
```

`201`:

```json
{
  "id": 2, "userId": 3, "leaveType": "Casual", "startDate": "2027-01-18", "endDate": "2027-01-18",
  "halfDay": true, "days": 0.5, "status": "PENDING_MANAGER"
}
```

### Balances of all employees

`GET /api/v1/hrms/school/{schoolId}/leave-balances`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Page<EmployeeLeaveBalanceResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `20` | min 1; max 100 |

```http
GET /api/v1/hrms/school/1/leave-balances?page=0&size=20
```

`200`, shortened:

```json
{
  "content": [
    {
      "userId": 2, "employeeCode": "EMP-001", "employeeName": "Asha Rao", "department": null,
      "designation": "Principal", "staffType": null,
      "balances": [
        {
          "leaveTypeId": 1, "leaveType": "Casual", "longLeave": false, "paid": true,
          "daysPerYear": 10.0, "approvedDays": 0, "pendingDays": 0, "availableDays": 10.0
        }
      ]
    }
  ],
  "number": 0, "size": 20, "totalElements": 4, "totalPages": 1
}
```

### Leave types

`GET /api/v1/hrms/school/{schoolId}/leave-types`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `LeaveTypeResponse[]`

```http
GET /api/v1/hrms/school/1/leave-types
```

`200`, shortened:

```json
[
  {
    "id": 1, "typeName": "Casual", "daysPerYear": 12.0, "needsHrApproval": false, "longLeave": false,
    "paid": true, "status": "ACTIVE"
  }
]
```

### Create a leave type

`POST /api/v1/hrms/school/{schoolId}/leave-types`

**Who:** Module `HRMS`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateLeaveTypeRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `typeName` | `string` | yes | at most 100 characters; not only spaces |
| `daysPerYear` | `number` | no | min 0.5; max 366; at most 1 decimals, 3 digits before them |
| `needsHrApproval` | `boolean` | yes |  |
| `longLeave` | `boolean` | yes |  |
| `paid` | `boolean` | yes |  |

- `daysPerYear` left out: no limit.
- `longLeave`: weekly offs and holidays count too, for example maternity.

```http
POST /api/v1/hrms/school/1/leave-types
Content-Type: application/json

{
  "typeName": "Casual", "daysPerYear": 12, "needsHrApproval": false, "longLeave": false, "paid": true
}
```

`201`:

```json
{"message": "Leave type created successfully."}
```

### Update a leave type

`PUT /api/v1/hrms/school/{schoolId}/leave-types/{typeId}`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Message`

Body: `UpdateLeaveTypeRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `typeName` | `string` | yes | at most 100 characters; not only spaces |
| `daysPerYear` | `number` | no | min 0.5; max 366; at most 1 decimals, 3 digits before them |
| `needsHrApproval` | `boolean` | yes |  |
| `longLeave` | `boolean` | yes |  |
| `paid` | `boolean` | yes |  |
| `status` | `LeaveTypeStatus` | yes | one of the values of LeaveTypeStatus |

- Always send `daysPerYear`, otherwise there is no limit any more.

```http
PUT /api/v1/hrms/school/1/leave-types/1
Content-Type: application/json

{
  "typeName": "Casual", "daysPerYear": 10, "needsHrApproval": false, "longLeave": false, "paid": true,
  "status": "ACTIVE"
}
```

`200`:

```json
{"message": "Leave type updated successfully."}
```

### Holidays

`GET /api/v1/hrms/school/{schoolId}/holidays`

**Who:** Every employee, IT admin. The school needs `HRMS`. **Answer:** `200`, `HolidayResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `from` | `DateText` | 1 January of this year |  |
| `to` | `DateText` | 31 December of this year |  |

- One row per day. Send both dates for another year than this one.

```http
GET /api/v1/hrms/school/1/holidays?from=2026-12-28&to=2027-03-28
```

`200`, shortened:

```json
[{"id": 1, "date": "2027-02-26", "holidayName": "Winter break"}]
```

### Add holidays

`POST /api/v1/hrms/school/{schoolId}/holidays`

**Who:** Module `HRMS`, or IT admin. **Answer:** `201`, `Message`

Body: `CreateHolidayRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `holidayName` | `string` | yes | at most 100 characters; not only spaces |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | no |  |

Checks over several fields. The name is the key in `errors`:

- `validPeriod`: The end date must be on or after the start date, at most 100 days later.

- Without `endDate` it is one day. Days that are holidays already are skipped.
- Leaves on these days get the days back.

```http
POST /api/v1/hrms/school/1/holidays
Content-Type: application/json

{"holidayName": "Winter break", "startDate": "2027-02-26", "endDate": "2027-02-28"}
```

`201`:

```json
{"message": "Holidays added: 3."}
```

### Remove one holiday

`DELETE /api/v1/hrms/school/{schoolId}/holidays/{holidayId}`

**Who:** Module `HRMS`, or IT admin. **Answer:** `204`, `no body`

- Only this one day.

```http
DELETE /api/v1/hrms/school/1/holidays/3
```

### HR settings

`GET /api/v1/hrms/school/{schoolId}/settings`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `HrmsSettingsResponse`

- Without saved settings: Sunday, and April.

```http
GET /api/v1/hrms/school/1/settings
```

`200`:

```json
{"weeklyOffs": ["SUNDAY"], "leaveYearStartMonth": 4}
```

### Save the HR settings

`PUT /api/v1/hrms/school/{schoolId}/settings`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Message`

Body: `HrmsSettingsRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `weeklyOffs` | `DayOfWeek[]` | yes | at most 6 items; one of the values of DayOfWeek |
| `leaveYearStartMonth` | `number` | yes | min 1; max 12 |

- `weeklyOffs: []` means that no day is off. The weekly offs are also used for the students.

```http
PUT /api/v1/hrms/school/1/settings
Content-Type: application/json

{"weeklyOffs": ["SUNDAY"], "leaveYearStartMonth": 4}
```

`200`:

```json
{"message": "Settings saved successfully."}
```

### Staff attendance of a day

`GET /api/v1/hrms/school/{schoolId}/attendance`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `AttendanceSheetResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `date` | `DateText` | today |  |

- Not in pages. With `dayOff` nobody can be marked.
- `ON_LEAVE` cannot be changed. With `halfDayLeave: true`, `status` is about the other half.

```http
GET /api/v1/hrms/school/1/attendance?date=2026-12-28
```

`200`, shortened:

```json
{
  "date": "2026-12-28", "dayOff": null,
  "employees": [
    {
      "userId": 2, "employeeCode": "EMP-001", "employeeName": "Asha Rao", "department": null,
      "designation": "Principal", "staffType": null, "status": "NOT_MARKED", "leaveType": null,
      "halfDayLeave": false
    }
  ]
}
```

### Save the staff attendance

`PUT /api/v1/hrms/school/{schoolId}/attendance`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Message`

Body: `SaveAttendanceRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `date` | `DateText` | yes |  |
| `entries` | `SaveAttendanceRequestEntry[]` | yes | at least 1; at most 1000 items |

`SaveAttendanceRequestEntry`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `userId` | `number` | yes | more than 0 |
| `status` | `AttendanceMark` | yes | one of the values of AttendanceMark |

Checks over several fields. The name is the key in `errors`:

- `everyEmployeeOnce`: An employee can be listed only once.

- Send only who was changed. Others stay as they are.
- `status` is `PRESENT`, `ABSENT` or `HALF_DAY`.
- 409 on a day off, or for somebody on approved leave.

```http
PUT /api/v1/hrms/school/1/attendance
Content-Type: application/json

{
  "date": "2026-12-28",
  "entries": [{"userId": 3, "status": "PRESENT"}, {"userId": 4, "status": "HALF_DAY"}]
}
```

`200`:

```json
{"message": "Attendance saved successfully."}
```

### Report of a month

`GET /api/v1/hrms/school/{schoolId}/attendance/report`

**Who:** Module `HRMS`, or IT admin. **Answer:** `200`, `Page<MonthlyAttendanceResponse>`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `month` | `MonthText` | this month |  |
| `page` | `number` | `0` | min 0; max 1000000 |
| `size` | `number` | `50` | min 1; max 100 |

- `presentDays` + `absentDays` + `leaveDays` + `notMarkedDays` = `workingDays`. This month counts up to today.

```http
GET /api/v1/hrms/school/1/attendance/report?month=2026-12&page=0&size=50
```

`200`, shortened:

```json
{
  "content": [
    {
      "userId": 2, "employeeCode": "EMP-001", "employeeName": "Asha Rao", "department": null,
      "designation": "Principal", "staffType": null,
      "totals": {
        "workingDays": 24, "presentDays": 0.0, "absentDays": 0.0, "leaveDays": 0.0,
        "notMarkedDays": 24.0
      }
    }
  ],
  "number": 0, "size": 50, "totalElements": 4, "totalPages": 1
}
```

### My attendance of a month

`GET /api/v1/hrms/me/attendance`

**Who:** Every employee. Not the IT admin. The school needs `HRMS`. **Answer:** `200`, `MyAttendanceResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `month` | `MonthText` | this month |  |

- `days` has every day with its status, for a calendar.

```http
GET /api/v1/hrms/me/attendance?month=2026-12
```

`200`, shortened:

```json
{
  "month": "2026-12",
  "totals": {
    "workingDays": 24, "presentDays": 1.0, "absentDays": 0.0, "leaveDays": 0.0, "notMarkedDays": 23.0
  },
  "days": [{"date": "2026-12-01", "status": "NOT_MARKED", "note": null, "halfDayLeave": false}]
}
```

## 19. School calendar

Holidays (from HR) and events (from the Super Admin) together. Every school has it.

| Action | Call | Who |
|---|---|---|
| Calendar of a period | `GET /api/v1/calendar/school/{schoolId}` | Every logged-in user of the school |
| Next items, for the dashboard | `GET /api/v1/calendar/school/{schoolId}/upcoming` | Every logged-in user of the school |
| Create an event | `POST /api/v1/calendar/school/{schoolId}/events` | Super Admin, IT admin |
| Update an event | `PUT /api/v1/calendar/school/{schoolId}/events/{eventId}` | Super Admin, IT admin |
| Delete an event | `DELETE /api/v1/calendar/school/{schoolId}/events/{eventId}` | Super Admin, IT admin |

### Calendar of a period

`GET /api/v1/calendar/school/{schoolId}`

**Who:** Every logged-in user of the school. **Answer:** `200`, `CalendarItemResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `from` | `DateText` | the start of the month |  |
| `to` | `DateText` | the end of the month |  |

- At most one year. Weekly offs are not in it.
- An item can start before `from` or end after `to`.
- Only an `EVENT` has an `eventId` and can be edited. A `HOLIDAY` is changed in HR.

```http
GET /api/v1/calendar/school/1?from=2026-12-28&to=2027-03-28
```

`200`, shortened:

```json
[
  {
    "type": "EVENT", "eventId": 1, "heading": "Annual gathering", "description": null,
    "startDate": "2027-01-09", "endDate": "2027-01-09"
  }
]
```

### Next items, for the dashboard

`GET /api/v1/calendar/school/{schoolId}/upcoming`

**Who:** Every logged-in user of the school. **Answer:** `200`, `CalendarItemResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `limit` | `number` | `10` | min 1; max 50 |

```http
GET /api/v1/calendar/school/1/upcoming?limit=5
```

`200`, shortened:

```json
[
  {
    "type": "EVENT", "eventId": 1, "heading": "Annual gathering", "description": null,
    "startDate": "2027-01-09", "endDate": "2027-01-09"
  }
]
```

### Create an event

`POST /api/v1/calendar/school/{schoolId}/events`

**Who:** Super Admin, IT admin. **Answer:** `201`, `CreateSchoolEventResponse`

Body: `SchoolEventRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `heading` | `string` | yes | at most 150 characters; not only spaces |
| `description` | `string` | no | at most 500 characters |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | no |  |

Checks over several fields. The name is the key in `errors`:

- `validPeriod`: The end date must be on or after the start date, at most 100 days later.

- An event is not a day off. Attendance goes on.
- The same heading on the same start date only once (409).

```http
POST /api/v1/calendar/school/1/events
Content-Type: application/json

{
  "heading": "Annual gathering", "description": "In the main hall, parents are invited",
  "startDate": "2027-01-09", "endDate": "2027-01-10"
}
```

`201`:

```json
{"id": 1, "message": "Event created successfully."}
```

### Update an event

`PUT /api/v1/calendar/school/{schoolId}/events/{eventId}`

**Who:** Super Admin, IT admin. **Answer:** `200`, `Message`

Body: `SchoolEventRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `heading` | `string` | yes | at most 150 characters; not only spaces |
| `description` | `string` | no | at most 500 characters |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | no |  |

Checks over several fields. The name is the key in `errors`:

- `validPeriod`: The end date must be on or after the start date, at most 100 days later.

- Without `endDate` it becomes one day, and without `description` that is removed.

```http
PUT /api/v1/calendar/school/1/events/1
Content-Type: application/json

{"heading": "Annual gathering", "description": null, "startDate": "2027-01-09", "endDate": null}
```

`200`:

```json
{"message": "Event updated successfully."}
```

### Delete an event

`DELETE /api/v1/calendar/school/{schoolId}/events/{eventId}`

**Who:** Super Admin, IT admin. **Answer:** `204`, `no body`

```http
DELETE /api/v1/calendar/school/1/events/2
```

## 20. Timetable

The Super Admin sets the timings once for the whole school. Then the class teacher fills the week of the own class.
For the grid: `periods` are the rows, the days are the columns, and `slots` are the cells.

| Action | Call | Who |
|---|---|---|
| School timings | `GET /api/v1/timetable/school/{schoolId}/timings` | Every employee, IT admin. The school needs `TIMETABLE_MGMT` |
| Create the timings | `POST /api/v1/timetable/school/{schoolId}/timings` | Super Admin, IT admin. The school needs `TIMETABLE_MGMT` |
| Update the timings | `PUT /api/v1/timetable/school/{schoolId}/timings` | Super Admin, IT admin. The school needs `TIMETABLE_MGMT` |
| Timetable of a class | `GET /api/v1/timetable/school/{schoolId}/classes/{classId}` | Every employee, IT admin. The school needs `TIMETABLE_MGMT` |
| Timetable of a teacher | `GET /api/v1/timetable/school/{schoolId}/teachers/{teacherId}` | Every employee, IT admin. The school needs `TIMETABLE_MGMT` |
| Add lessons | `POST /api/v1/timetable/school/{schoolId}/classes/{classId}/slots` | Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT` |
| Change a lesson | `PUT /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT` |
| Remove a lesson | `DELETE /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT` |

### School timings

`GET /api/v1/timetable/school/{schoolId}/timings`

**Who:** Every employee, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `200`, `SchoolTimingResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- 404 "not set yet" is normal at the start: show the form to create them.

```http
GET /api/v1/timetable/school/1/timings
```

`200`:

```json
{
  "academicYearId": 1, "yearName": "2026-2027", "startTime": "08:00", "endTime": "14:00",
  "numberOfPeriods": 2,
  "periods": [
    {"id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45"},
    {"id": 2, "type": "BREAK", "name": "Short break", "startTime": "08:45", "endTime": "09:00"},
    {"id": 3, "type": "PERIOD", "name": "Period 2", "startTime": "09:00", "endTime": "09:45"}
  ]
}
```

### Create the timings

`POST /api/v1/timetable/school/{schoolId}/timings`

**Who:** Super Admin, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `201`, `Message`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

Body: `SchoolTimingRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `startTime` | `TimeText` | yes | `HH:mm` |
| `endTime` | `TimeText` | yes | `HH:mm` |
| `periods` | `SchoolTimingRequestPeriod[]` | yes | at least 1; at most 30 items |

`SchoolTimingRequestPeriod`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `id` | `number` | no | more than 0 |
| `type` | `PeriodType` | yes | one of the values of PeriodType |
| `name` | `string` | yes | at most 50 characters; not only spaces |
| `startTime` | `TimeText` | yes | `HH:mm` |
| `endTime` | `TimeText` | yes | `HH:mm` |

- Only once (409, then update).
- Periods and breaks are inside the school time, do not overlap, and have different names.
- At least one `PERIOD`.

```http
POST /api/v1/timetable/school/1/timings
Content-Type: application/json

{
  "startTime": "08:00", "endTime": "14:00",
  "periods": [
    {"type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45"},
    {"type": "BREAK", "name": "Short break", "startTime": "08:45", "endTime": "09:00"},
    {"type": "PERIOD", "name": "Period 2", "startTime": "09:00", "endTime": "09:45"}
  ]
}
```

`201`:

```json
{"message": "School timings saved successfully."}
```

### Update the timings

`PUT /api/v1/timetable/school/{schoolId}/timings`

**Who:** Super Admin, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `200`, `Message`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |
| `removeLessons` | `boolean` | `false` |  |

Body: `SchoolTimingRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `startTime` | `TimeText` | yes | `HH:mm` |
| `endTime` | `TimeText` | yes | `HH:mm` |
| `periods` | `SchoolTimingRequestPeriod[]` | yes | at least 1; at most 30 items |

`SchoolTimingRequestPeriod`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `id` | `number` | no | more than 0 |
| `type` | `PeriodType` | yes | one of the values of PeriodType |
| `name` | `string` | yes | at most 50 characters; not only spaces |
| `startTime` | `TimeText` | yes | `HH:mm` |
| `endTime` | `TimeText` | yes | `HH:mm` |

- Send the whole day, and **the `id` of every period that stays**. Without an `id` it is a new period, and the lessons of the old one would be lost.
- A period with lessons that is removed or becomes a break: 409 "Please confirm", then `removeLessons=true`.

```http
PUT /api/v1/timetable/school/1/timings
Content-Type: application/json

{
  "startTime": "08:00", "endTime": "14:00",
  "periods": [
    {"id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45"},
    {"id": 2, "type": "BREAK", "name": "Short break", "startTime": "08:45", "endTime": "09:00"},
    {"id": 3, "type": "PERIOD", "name": "Period 2", "startTime": "09:00", "endTime": "09:45"}
  ]
}
```

`200`:

```json
{"message": "School timings updated successfully."}
```

### Timetable of a class

`GET /api/v1/timetable/school/{schoolId}/classes/{classId}`

**Who:** Every employee, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `200`, `ClassTimetableResponse`

- `canEdit` says whether to show the buttons. `subjects` is for the dropdown of a new lesson.
- `periods` is empty while the timings are not set.

```http
GET /api/v1/timetable/school/1/classes/1
```

`200`, shortened:

```json
{
  "classId": 1, "className": "Class 9", "sectionName": "A", "room": "Room 91", "academicYearId": 1,
  "yearName": "2026-2027",
  "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
  "canEdit": true,
  "periods": [
    {"id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45"},
    {"id": 2, "type": "BREAK", "name": "Short break", "startTime": "08:45", "endTime": "09:00"},
    {"id": 3, "type": "PERIOD", "name": "Period 2", "startTime": "09:00", "endTime": "09:45"}
  ],
  "subjects": [
    {
      "id": 4, "subjectName": "English", "subjectCode": "ENG-100",
      "teacher": {"id": 4, "employeeCode": "EMP-103", "firstName": "Neha", "lastName": "Shah", "active": true}
    }
  ],
  "slots": [
    {
      "id": 1, "day": "MONDAY", "periodId": 1, "subjectId": 1, "subjectName": "Mathematics",
      "teacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
      "room": "Room 91"
    }
  ]
}
```

### Timetable of a teacher

`GET /api/v1/timetable/school/{schoolId}/teachers/{teacherId}`

**Who:** Every employee, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `200`, `TeacherTimetableResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- "My timetable": use your own user ID.

```http
GET /api/v1/timetable/school/1/teachers/3
```

`200`:

```json
{
  "teacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
  "academicYearId": 1, "yearName": "2026-2027",
  "periods": [
    {"id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45"},
    {"id": 2, "type": "BREAK", "name": "Short break", "startTime": "08:45", "endTime": "09:00"},
    {"id": 3, "type": "PERIOD", "name": "Period 2", "startTime": "09:00", "endTime": "09:45"}
  ],
  "slots": [
    {
      "id": 1, "day": "MONDAY", "periodId": 1, "subjectId": 1, "subjectName": "Mathematics",
      "classId": 1, "className": "Class 9", "sectionName": "A", "room": "Room 91"
    }
  ]
}
```

### Add lessons

`POST /api/v1/timetable/school/{schoolId}/classes/{classId}/slots`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `201`, `Message`

Body: `AddTimetableSlotsRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `slots` | `TimetableSlotRequest[]` | yes | at least 1; at most 210 items |

`TimetableSlotRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `subjectId` | `number` | yes | more than 0 |
| `day` | `DayOfWeek` | yes | one of the values of DayOfWeek |
| `periodId` | `number` | yes | more than 0 |
| `room` | `string` | no | at most 50 characters |

- One lesson or a whole week. The teacher comes from the subject.
- Only in a `PERIOD`, not in a break (400).
- Send `room` only for a lesson in another room than that of the class.
- 409: the teacher or the room is busy, or the subject has no teacher. The message names the clash.

```http
POST /api/v1/timetable/school/1/classes/1/slots
Content-Type: application/json

{
  "slots": [
    {"subjectId": 1, "day": "MONDAY", "periodId": 1},
    {"subjectId": 4, "day": "MONDAY", "periodId": 3, "room": "Language lab"}
  ]
}
```

`201`:

```json
{"message": "Timetable saved successfully."}
```

### Change a lesson

`PUT /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `200`, `Message`

Body: `TimetableSlotRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `subjectId` | `number` | yes | more than 0 |
| `day` | `DayOfWeek` | yes | one of the values of DayOfWeek |
| `periodId` | `number` | yes | more than 0 |
| `room` | `string` | no | at most 50 characters |

- Send all fields.

```http
PUT /api/v1/timetable/school/1/classes/1/slots/2
Content-Type: application/json

{"subjectId": 4, "day": "TUESDAY", "periodId": 3, "room": null}
```

`200`:

```json
{"message": "Timetable updated successfully."}
```

### Remove a lesson

`DELETE /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `TIMETABLE_MGMT`. **Answer:** `204`, `no body`

```http
DELETE /api/v1/timetable/school/1/classes/1/slots/2
```

## 21. Exams and report cards

```
Exam:   DRAFT → OPEN                     (the Super Admin opens it, before that no teacher sees it)
Class:  OPEN → LOCKED → OPEN again       (the class teacher locks, only the Super Admin opens again)
```

Marks can be changed while both are `OPEN`. Report cards exist while the class is `LOCKED`.

| Action | Call | Who |
|---|---|---|
| Grades | `GET /api/v1/exams/school/{schoolId}/grades` | Every employee, IT admin. The school needs `EXAMINATION` |
| Set the grades | `PUT /api/v1/exams/school/{schoolId}/grades` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Exams | `GET /api/v1/exams/school/{schoolId}` | Every employee, IT admin. The school needs `EXAMINATION` |
| Create an exam | `POST /api/v1/exams/school/{schoolId}` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Progress of every class | `GET /api/v1/exams/school/{schoolId}/{examId}` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Update an exam | `PUT /api/v1/exams/school/{schoolId}/{examId}` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Open the exam for the teachers | `POST /api/v1/exams/school/{schoolId}/{examId}/open` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Delete an exam | `DELETE /api/v1/exams/school/{schoolId}/{examId}` | Super Admin, IT admin. The school needs `EXAMINATION` |
| One class with its subjects | `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}` | Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION` |
| Set what each subject is out of | `PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects` | Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION` |
| Students with their marks | `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks` | Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION` |
| Save marks | `PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks` | Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION` |
| Lock the marks of a class | `POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/lock` | Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION` |
| Open a locked class again | `POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/reopen` | Super Admin, IT admin. The school needs `EXAMINATION` |
| Report cards of a class | `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/results` | Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION` |
| Report card of one student | `GET /api/v1/exams/school/{schoolId}/{examId}/students/{studentId}/report-card` | Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION` |

### Grades

`GET /api/v1/exams/school/{schoolId}/grades`

**Who:** Every employee, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `GradesResponse`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- `grades` is empty when nothing was set. Report cards then have `grade: null`.

```http
GET /api/v1/exams/school/1/grades
```

`200`, shortened:

```json
{
  "academicYearId": 1, "yearName": "2026-2027",
  "grades": [
    {"grade": "A1", "minPercentage": 91},
    {"grade": "B1", "minPercentage": 61},
    {"grade": "D", "minPercentage": 33}
  ]
}
```

### Set the grades

`PUT /api/v1/exams/school/{schoolId}/grades`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |
| `changeLockedResults` | `boolean` | `false` |  |

Body: `SetGradesRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `grades` | `GradeRangeDto[]` | yes | at least 1; at most 20 items |

`GradeRangeDto`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `grade` | `string` | yes | at most 10 characters; not only spaces |
| `minPercentage` | `number` | yes | min 0; max 100; at most 2 decimals, 3 digits before them |

- The full list of the year. The lowest must start at 0. No name and no percentage twice.
- With locked classes: 409 "Please confirm", then `changeLockedResults=true`.

```http
PUT /api/v1/exams/school/1/grades
Content-Type: application/json

{
  "grades": [
    {"grade": "A1", "minPercentage": 91},
    {"grade": "B1", "minPercentage": 61},
    {"grade": "D", "minPercentage": 33},
    {"grade": "E", "minPercentage": 0}
  ]
}
```

`200`:

```json
{"message": "Grades saved successfully."}
```

### Exams

`GET /api/v1/exams/school/{schoolId}`

**Who:** Every employee, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ExamSummaryResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- A teacher gets only open exams with a class of their own in `myClasses`. `classTeacher: false` there: they only teach a subject.
- The Super Admin gets all.

```http
GET /api/v1/exams/school/1
```

`200`:

```json
[
  {
    "id": 1, "examName": "Mid-term exam", "description": "First half", "startDate": "2026-12-28",
    "endDate": "2027-01-03", "status": "OPEN", "totalClasses": 1, "lockedClasses": 0,
    "myClasses": [
      {
        "classId": 1, "className": "Class 9", "sectionName": "A", "status": "OPEN",
        "classTeacher": true
      }
    ]
  }
]
```

### Create an exam

`POST /api/v1/exams/school/{schoolId}`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `201`, `CreateExamResponse`

Body: `CreateExamRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `academicYearId` | `number` | no | more than 0 |
| `examName` | `string` | yes | at most 100 characters; not only spaces |
| `description` | `string` | no | at most 500 characters |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | yes |  |
| `classIds` | `number[]` | no | 1 to 500 items |

- It is a draft. Without `classIds` it is for all active classes.
- The start is in the academic year, and the end at most 180 days later.

```http
POST /api/v1/exams/school/1
Content-Type: application/json

{
  "examName": "Mid-term exam", "description": "First half", "startDate": "2026-12-28",
  "endDate": "2027-01-02", "classIds": [1]
}
```

`201`:

```json
{"id": 1, "message": "Exam created successfully."}
```

### Progress of every class

`GET /api/v1/exams/school/{schoolId}/{examId}`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ExamProgressResponse`

- For a progress bar: `marksEntered` of `marksExpected`.

```http
GET /api/v1/exams/school/1/1
```

`200`:

```json
{
  "id": 1, "examName": "Mid-term exam", "description": "First half", "startDate": "2026-12-28",
  "endDate": "2027-01-03", "status": "OPEN", "academicYearId": 1, "yearName": "2026-2027",
  "classes": [
    {
      "classId": 1, "className": "Class 9", "sectionName": "A",
      "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
      "status": "OPEN", "lockedAt": null, "students": 2, "subjects": 1, "marksEntered": 2,
      "marksExpected": 2
    }
  ]
}
```

### Update an exam

`PUT /api/v1/exams/school/{schoolId}/{examId}`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

Body: `UpdateExamRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `examName` | `string` | yes | at most 100 characters; not only spaces |
| `description` | `string` | no | at most 500 characters |
| `startDate` | `DateText` | yes |  |
| `endDate` | `DateText` | yes |  |
| `classIds` | `number[]` | no | 1 to 500 items |

- `classIds` is the full list, and stays when it is left out. A class with marks cannot be taken out (409).

```http
PUT /api/v1/exams/school/1/1
Content-Type: application/json

{
  "examName": "Mid-term exam", "description": "First half", "startDate": "2026-12-28",
  "endDate": "2027-01-03", "classIds": [1]
}
```

`200`:

```json
{"message": "Exam updated successfully."}
```

### Open the exam for the teachers

`POST /api/v1/exams/school/{schoolId}/{examId}/open`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

- No body. It cannot be closed again.

```http
POST /api/v1/exams/school/1/1/open
```

`200`:

```json
{"message": "The exam is open for the teachers."}
```

### Delete an exam

`DELETE /api/v1/exams/school/{schoolId}/{examId}`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `204`, `no body`

- Only without marks (409).

```http
DELETE /api/v1/exams/school/1/2
```

### One class with its subjects

`GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}`

**Who:** Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ExamClassResponse`

- `inExam: false`: it is not set yet what the subject is out of.
- A teacher of a subject gets only that subject.

```http
GET /api/v1/exams/school/1/1/classes/1
```

`200`, shortened:

```json
{
  "examId": 1, "examName": "Mid-term exam", "startDate": "2026-12-28", "endDate": "2027-01-03",
  "examStatus": "OPEN",
  "classDetails": {
    "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
    "yearName": "2026-2027"
  },
  "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
  "status": "OPEN", "lockedAt": null, "reopenedAt": null, "canSetSubjects": true, "canLock": true,
  "subjects": [
    {
      "subjectId": 4, "subjectName": "English", "subjectCode": "ENG-100",
      "teacher": {"id": 4, "employeeCode": "EMP-103", "firstName": "Neha", "lastName": "Shah", "active": true},
      "inExam": false, "theoryMaxMarks": null, "theoryPassingMarks": null, "practicalMaxMarks": null,
      "practicalPassingMarks": null, "students": 2, "entered": 0, "canEnterMarks": false
    }
  ]
}
```

### Set what each subject is out of

`PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `removeMarks` | `boolean` | `false` |  |

Body: `SetExamSubjectsRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `subjects` | `SetExamSubjectsRequestSubject[]` | yes | at least 1; at most 100 items |

`SetExamSubjectsRequestSubject`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `subjectId` | `number` | yes | more than 0 |
| `theoryMaxMarks` | `number` | no | more than 0; max 1000; at most 2 decimals, 4 digits before them |
| `theoryPassingMarks` | `number` | no | min 0; max 1000; at most 2 decimals, 4 digits before them |
| `practicalMaxMarks` | `number` | no | more than 0; max 1000; at most 2 decimals, 4 digits before them |
| `practicalPassingMarks` | `number` | no | min 0; max 1000; at most 2 decimals, 4 digits before them |

- The full list. A subject that is left out has no exam.
- Theory, practical, or both. Each needs the maximum **and** the passing marks.
- Marks would be lost: 409 "Please confirm", then `removeMarks=true`.

```http
PUT /api/v1/exams/school/1/1/classes/1/subjects
Content-Type: application/json

{
  "subjects": [
    {
      "subjectId": 1, "theoryMaxMarks": 50, "theoryPassingMarks": 18, "practicalMaxMarks": 20,
      "practicalPassingMarks": 7
    }
  ]
}
```

`200`:

```json
{"message": "Subjects saved successfully."}
```

### Students with their marks

`GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks`

**Who:** Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ExamMarksResponse`

- 409: the class teacher has not set yet what the subject is out of.
- `theoryMaxMarks: null`: the subject has no theory, so hide that column. The same for practical.

```http
GET /api/v1/exams/school/1/1/classes/1/subjects/1/marks
```

`200`, shortened:

```json
{
  "examId": 1, "examName": "Mid-term exam",
  "classDetails": {
    "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
    "yearName": "2026-2027"
  },
  "status": "OPEN", "canEnterMarks": true,
  "subject": {
    "subjectId": 1, "subjectName": "Mathematics", "subjectCode": "MAT-100",
    "teacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
    "theoryMaxMarks": 50, "theoryPassingMarks": 18, "practicalMaxMarks": 20,
    "practicalPassingMarks": 7
  },
  "students": [
    {
      "studentId": 1, "rollNumber": "1", "studentName": "Asha Suresh Patil", "theory": 40.5,
      "theoryAbsent": false, "practical": 18, "practicalAbsent": false, "notApplicable": false,
      "complete": true, "savedBy": "Ravi Kumar", "savedAt": "2026-12-28T22:46:34.027414"
    }
  ]
}
```

### Save marks

`PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks`

**Who:** Teacher of the subject, class teacher, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `SaveExamMarksResponse`

Body: `SaveExamMarksRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `marks` | `SaveExamMarksRequestMark[]` | yes | at least 1; at most 1000 items |

`SaveExamMarksRequestMark`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentId` | `number` | yes | more than 0 |
| `theory` | `number` | no | min 0; max 1000; at most 2 decimals, 4 digits before them |
| `theoryAbsent` | `boolean` | no |  |
| `practical` | `number` | no | min 0; max 1000; at most 2 decimals, 4 digits before them |
| `practicalAbsent` | `boolean` | no |  |
| `notApplicable` | `boolean` | no |  |

- Send all students or only some. For a student who is sent, everything is replaced.
- Only `studentId`: the marks are removed.
- Not allowed together: marks and absent, or `notApplicable` with anything else (400).
- Check in the UI: not above the maximum, at most 2 decimals.

```http
PUT /api/v1/exams/school/1/1/classes/1/subjects/1/marks
Content-Type: application/json

{
  "marks": [
    {"studentId": 1, "theory": 40.5, "practical": 18},
    {"studentId": 2, "theoryAbsent": true, "practical": 15}
  ]
}
```

`200`:

```json
{"message": "Marks saved successfully.", "students": 2, "entered": 2}
```

### Lock the marks of a class

`POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/lock`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

- No body. Every student needs marks, absent or not applicable in every subject. Otherwise 409, and the message says what is missing.
- Ask before: only the Super Admin can open it again.

```http
POST /api/v1/exams/school/1/1/classes/1/lock
```

`200`:

```json
{"message": "Marks locked successfully. The report cards are ready."}
```

### Open a locked class again

`POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/reopen`

**Who:** Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `Message`

- No body. The report cards are hidden until the next lock.

```http
POST /api/v1/exams/school/1/1/classes/1/reopen
```

`200`:

```json
{"message": "The marks can be changed again."}
```

### Report cards of a class

`GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/results`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ClassResultsResponse`

- To print all together. 409 before the lock.

```http
GET /api/v1/exams/school/1/1/classes/1/results
```

`200`, shortened:

```json
{
  "header": {
    "school": {
      "schoolName": "Green Valley School", "board": "CBSE", "addressLine1": "1 Test Road",
      "addressLine2": null, "city": "Mumbai", "state": "Maharashtra", "pincode": "411001",
      "contactNumber": "+91 00000 00001"
    },
    "examId": 1, "examName": "Mid-term exam", "startDate": "2026-12-28", "endDate": "2027-01-03",
    "classDetails": {
      "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
      "yearName": "2026-2027"
    },
    "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
    "lockedAt": "2026-12-28T22:46:34.144856",
    "grades": [
      {"grade": "A1", "minPercentage": 91},
      {"grade": "B1", "minPercentage": 61},
      {"grade": "D", "minPercentage": 33}
    ]
  },
  "totalStudents": 2, "passed": 1, "failed": 1,
  "students": [
    {
      "studentId": 1, "admissionNumber": "ADM-001", "rollNumber": "1",
      "studentName": "Asha Suresh Patil", "gender": "FEMALE", "dateOfBirth": "2012-06-12",
      "guardianName": "Suresh Patil",
      "subjects": [
        {
          "subjectId": 1, "subjectName": "Mathematics", "subjectCode": "MAT-100",
          "theory": {"marks": 40.5, "absent": false, "maxMarks": 50, "passingMarks": 18},
          "practical": {"marks": 18, "absent": false, "maxMarks": 20, "passingMarks": 7},
          "marks": 58.5, "maxMarks": 70, "percentage": 83.57, "grade": "B1", "result": "PASS"
        }
      ],
      "totalMarks": 58.5, "totalMaxMarks": 70, "percentage": 83.57, "grade": "B1", "result": "PASS"
    }
  ]
}
```

### Report card of one student

`GET /api/v1/exams/school/{schoolId}/{examId}/students/{studentId}/report-card`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `EXAMINATION`. **Answer:** `200`, `ReportCardResponse`

- `theory` or `practical` is null when the subject has none.
- Print `AB` when `absent` is true. Absent is 0 marks and never a pass.
- Take percentage, grade and result from the answer. Do not calculate them again.

```http
GET /api/v1/exams/school/1/1/students/1/report-card
```

`200`, shortened:

```json
{
  "header": {
    "school": {
      "schoolName": "Green Valley School", "board": "CBSE", "addressLine1": "1 Test Road",
      "addressLine2": null, "city": "Mumbai", "state": "Maharashtra", "pincode": "411001",
      "contactNumber": "+91 00000 00001"
    },
    "examId": 1, "examName": "Mid-term exam", "startDate": "2026-12-28", "endDate": "2027-01-03",
    "classDetails": {
      "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
      "yearName": "2026-2027"
    },
    "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
    "lockedAt": "2026-12-28T22:46:34.144856",
    "grades": [
      {"grade": "A1", "minPercentage": 91},
      {"grade": "B1", "minPercentage": 61},
      {"grade": "D", "minPercentage": 33}
    ]
  },
  "student": {
    "studentId": 1, "admissionNumber": "ADM-001", "rollNumber": "1",
    "studentName": "Asha Suresh Patil", "gender": "FEMALE", "dateOfBirth": "2012-06-12",
    "guardianName": "Suresh Patil",
    "subjects": [
      {
        "subjectId": 1, "subjectName": "Mathematics", "subjectCode": "MAT-100",
        "theory": {"marks": 40.5, "absent": false, "maxMarks": 50, "passingMarks": 18},
        "practical": {"marks": 18, "absent": false, "maxMarks": 20, "passingMarks": 7}, "marks": 58.5,
        "maxMarks": 70, "percentage": 83.57, "grade": "B1", "result": "PASS"
      }
    ],
    "totalMarks": 58.5, "totalMaxMarks": 70, "percentage": 83.57, "grade": "B1", "result": "PASS"
  }
}
```

## 22. Promotion to the next year

The class teacher proposes, and the Super Admin decides. Nobody moves before the approval. `classId` is always the class of
the **old** year.

| `decision` | Who | Afterwards |
|---|---|---|
| `PROMOTE` | Class teacher, Super Admin | In the new class |
| `REPEAT` | Super Admin | In the same class of the new year |
| `LEFT` | Class teacher, Super Admin | Student is `TRANSFERRED` |
| `PASSED_OUT` | Class teacher, Super Admin | Student is `PASSED_OUT` |
| `null` | | The Super Admin must still decide |

A student who failed always starts with `null`. The class teacher can only change that to `LEFT`.

| Action | Call | Who |
|---|---|---|
| All classes with their status | `GET /api/v1/promotions/school/{schoolId}/requests` | Super Admin, IT admin |
| One class with its students | `GET /api/v1/promotions/school/{schoolId}/classes/{classId}` | Class teacher of this class, Super Admin, IT admin. The school needs `STUDENT_MGMT` |
| Send the request | `PUT /api/v1/promotions/school/{schoolId}/classes/{classId}/request` | Only the class teacher of this class. The school needs `STUDENT_MGMT` |
| Approve and move the students | `POST /api/v1/promotions/school/{schoolId}/classes/{classId}/approve` | Super Admin, IT admin. The school needs `STUDENT_MGMT` |
| Send the request back | `POST /api/v1/promotions/school/{schoolId}/classes/{classId}/return` | Super Admin, IT admin. The school needs `STUDENT_MGMT` |

### All classes with their status

`GET /api/v1/promotions/school/{schoolId}/requests`

**Who:** Super Admin, IT admin. **Answer:** `200`, `PromotionSummaryResponse[]`

| In the URL | Type | If left out | Rules |
|---|---|---|---|
| `yearId` | `number` | the current year | min 1 |

- `status` is null when nothing was sent.

```http
GET /api/v1/promotions/school/1/requests
```

`200`, shortened:

```json
[
  {
    "classId": 1, "className": "Class 9", "sectionName": "A",
    "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
    "status": "REQUESTED", "requestedAt": "2026-12-28T22:46:34.447992", "decidedAt": null,
    "students": 2, "alreadyInNewYear": 0
  }
]
```

### One class with its students

`GET /api/v1/promotions/school/{schoolId}/classes/{classId}`

**Who:** Class teacher of this class, Super Admin, IT admin. The school needs `STUDENT_MGMT`. **Answer:** `200`, `ClassPromotionResponse`

- `nextYear` is null: the next year is not prepared yet. Show that, and hide the form.
- `newClassId` is there before the approval: the student was placed by hand and cannot be selected.
- Show a warning when `openExams` is above 0, or when a class would get more students than its `capacity`. The backend does not refuse that.

```http
GET /api/v1/promotions/school/1/classes/1
```

`200`, shortened:

```json
{
  "classDetails": {
    "classId": 1, "className": "Class 9", "sectionName": "A", "academicYearId": 1,
    "yearName": "2026-2027"
  },
  "classTeacher": {"id": 3, "employeeCode": "EMP-102", "firstName": "Ravi", "lastName": "Kumar", "active": true},
  "nextYear": {"academicYearId": 2, "yearName": "2027-2028"}, "status": "REQUESTED",
  "requestedAt": "2026-12-28T22:46:34.447992", "requestedBy": "Ravi Kumar", "decidedAt": null,
  "decidedBy": null, "note": null,
  "exam": {"examId": 1, "examName": "Mid-term exam", "endDate": "2027-01-03"}, "openExams": 0,
  "canRequest": false, "canApprove": true,
  "nextClasses": [{"classId": 5, "className": "Class 9", "sectionName": "A", "capacity": 40, "students": 0}],
  "students": [
    {
      "studentId": 1, "admissionNumber": "ADM-001", "rollNumber": "1",
      "studentName": "Asha Suresh Patil", "examResult": "PASS", "percentage": 83.57,
      "decision": "PROMOTE", "nextClassId": 4, "newClassId": null
    }
  ]
}
```

### Send the request

`PUT /api/v1/promotions/school/{schoolId}/classes/{classId}/request`

**Who:** Only the class teacher of this class. The school needs `STUDENT_MGMT`. **Answer:** `200`, `PromotionResponse`

Body: `PromotionRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `nextClassId` | `number` | no | more than 0 |
| `lastClass` | `boolean` | no |  |
| `exceptions` | `PromotionDecisionRequest[]` | no | at most 1000 items |

`PromotionDecisionRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentId` | `number` | yes | more than 0 |
| `decision` | `PromotionDecision` | no | one of the values of PromotionDecision |
| `nextClassId` | `number` | no | more than 0 |

- Send `nextClassId` **or** `lastClass: true` (then everybody passes out), and only the exceptions.
- Sending again replaces the request. The same class name in the new year is refused (400).

```http
PUT /api/v1/promotions/school/1/classes/1/request
Content-Type: application/json

{"nextClassId": 4, "exceptions": []}
```

`200`:

```json
{
  "message": "Promotion request sent to the Super Admin.", "promoted": 1, "repeated": 0, "left": 0,
  "passedOut": 0, "withoutDecision": 1, "alreadyInNewYear": 0
}
```

### Approve and move the students

`POST /api/v1/promotions/school/{schoolId}/classes/{classId}/approve`

**Who:** Super Admin, IT admin. The school needs `STUDENT_MGMT`. **Answer:** `200`, `PromotionResponse`

Body: `ApprovePromotionRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `requestedAt` | `DateTimeText` | no |  |
| `nextClassId` | `number` | no | more than 0 |
| `lastClass` | `boolean` | no |  |
| `decisions` | `PromotionDecisionRequest[]` | no | at most 1000 items |

`PromotionDecisionRequest`:

| Field | Type | Required | Rules |
|---|---|---|---|
| `studentId` | `number` | yes | more than 0 |
| `decision` | `PromotionDecision` | no | one of the values of PromotionDecision |
| `nextClassId` | `number` | no | more than 0 |

- **There is no undo.** Ask before.
- `requestedAt` must be sent **exactly as text** as it came. `new Date()` cuts off the last digits, and the answer is then 409.
- 409 "changed in the meantime": load the class again.
- Send only decisions that are new or different. All with `null` must be decided.
- Without a request, leave `requestedAt` out and send `nextClassId` or `lastClass`.

```http
POST /api/v1/promotions/school/1/classes/1/approve
Content-Type: application/json

{"requestedAt": "2026-12-28T22:46:34.447992", "decisions": [{"studentId": 2, "decision": "REPEAT"}]}
```

`200`:

```json
{
  "message": "Class promoted successfully.", "promoted": 1, "repeated": 1, "left": 0, "passedOut": 0,
  "withoutDecision": 0, "alreadyInNewYear": 0
}
```

### Send the request back

`POST /api/v1/promotions/school/{schoolId}/classes/{classId}/return`

**Who:** Super Admin, IT admin. The school needs `STUDENT_MGMT`. **Answer:** `200`, `Message`

Body: `ReturnPromotionRequest`

| Field | Type | Required | Rules |
|---|---|---|---|
| `reason` | `string` | yes | at most 300 characters; not only spaces |

- The class teacher sees the reason in `note`.

```http
POST /api/v1/promotions/school/1/classes/1/return
Content-Type: application/json

{"reason": "Please check the sections of Class 10."}
```

`200`:

```json
{"message": "The request was sent back."}
```

## 23. All types

Copy them into the project. `| null` in an answer means that the field is always there but can be null. In a request, a
field with `?` can be left out.

```ts
type DateText = string;     // "2026-12-28"
type DateTimeText = string; // "2026-12-28T11:20:05.123456", Indian time, no offset
type UtcText = string;      // "2026-12-28T17:15:11.123456Z", only in schools
type TimeText = string;     // "08:45"
type MonthText = string;    // "2026-12"

interface Message { message: string }
interface Page<T> {
  content: T[];
  number: number;        // this page, the first is 0
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean; last: boolean; empty: boolean; numberOfElements: number;
}

// Fixed values
type AcademicRecordStatus = "ACTIVE" | "INACTIVE";
type AcademicYearStatus = "UPCOMING" | "CURRENT" | "ARCHIVED";
type AttendanceDayStatus = "PRESENT" | "ABSENT" | "HALF_DAY" | "ON_LEAVE" | "HOLIDAY" | "WEEKLY_OFF" | "NOT_MARKED";
type AttendanceMark = "PRESENT" | "ABSENT" | "HALF_DAY";
type BloodGroup = "A_POSITIVE" | "A_NEGATIVE" | "B_POSITIVE" | "B_NEGATIVE" | "AB_POSITIVE" | "AB_NEGATIVE" | "O_POSITIVE" | "O_NEGATIVE";
type CalendarItemType = "HOLIDAY" | "EVENT";
type ChargeFrequency = "YEARLY" | "SEMESTER";
type DayOfWeek = "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";
type EmploymentStatus = "ACTIVE" | "ON_LEAVE" | "NOTICE_PERIOD" | "RESIGNED" | "TERMINATED" | "RETIRED";
type EmploymentType = "FULL_TIME" | "PART_TIME" | "CONTRACT" | "TEMPORARY" | "INTERN";
type ExamClassStatus = "OPEN" | "LOCKED";
type ExamResult = "PASS" | "FAIL" | "NOT_APPLICABLE";
type ExamStatus = "DRAFT" | "OPEN";
type FeeAssignmentStatus = "NOT_ASSIGNED" | "PARTLY_ASSIGNED" | "ASSIGNED";
type FeeRecordStatus = "ACTIVE" | "INACTIVE";
type Gender = "MALE" | "FEMALE" | "OTHER" | "NOT_SPECIFIED";
type GuardianRelationship = "FATHER" | "MOTHER" | "GRANDPARENT" | "SIBLING" | "RELATIVE" | "LEGAL_GUARDIAN" | "OTHER";
type LeaveDecision = "APPROVED" | "REJECTED";
type LeaveStatus = "PENDING_MANAGER" | "PENDING_HR" | "APPROVED" | "REJECTED" | "CANCELLED";
type LeaveTypeStatus = "ACTIVE" | "INACTIVE";
type PaymentMode = "CASH" | "UPI" | "BANK_TRANSFER" | "CARD" | "CHEQUE";
type PeriodType = "PERIOD" | "BREAK";
type PromotionDecision = "PROMOTE" | "REPEAT" | "LEFT" | "PASSED_OUT";
type PromotionStatus = "REQUESTED" | "RETURNED" | "APPROVED";
type SchoolStatus = "ACTIVE" | "INACTIVE" | "SUSPENDED" | "EXPIRED";
type SchoolSetupStatus = "MODULES_MISSING" | "PRINCIPAL_MISSING" | "COMPLETE";
type StaffType = "TEACHING" | "NON_TEACHING";
type StudentAttendanceStatus = "PRESENT" | "ABSENT";
type StudentFeeStatus = "ACTIVE" | "CANCELLED";
type StudentRecordStatus = "ACTIVE" | "INACTIVE";
type StudentStatus = "ACTIVE" | "INACTIVE" | "TRANSFERRED" | "PASSED_OUT";
type UserStatus = "ACTIVE" | "BLOCKED" | "DELETED";

// Requests
interface AddTimetableSlotsRequest {
  slots: TimetableSlotRequest[];
}
interface AdminRegistrationRequest {
  firstName: string;
  lastName: string;
  username: string;
  password: string;
}
interface ApplyLeaveRequest {
  userId?: number | null;
  leaveTypeId: number;
  startDate: DateText;
  endDate: DateText;
  halfDay?: boolean | null;
  reason: string;
}
interface ApprovePromotionRequest {
  requestedAt?: DateTimeText | null;
  nextClassId?: number | null;
  lastClass?: boolean | null;
  decisions?: PromotionDecisionRequest[] | null;
}
interface AssignTeacherRequest {
  teacherId: number;
}
interface CreateClassRequest {
  academicYearId: number;
  className: string;
  sectionName?: string | null;
  room?: string | null;
  displayOrder: number;
  sectionCapacity: number;
  classTeacherId?: number | null;
}
interface CreateExamRequest {
  academicYearId?: number | null;
  examName: string;
  description?: string | null;
  startDate: DateText;
  endDate: DateText;
  classIds?: number[] | null;
}
interface CreateFeePaymentRequest {
  studentId: number;
  paymentDate: DateText;
  paymentMode: PaymentMode;
  referenceNumber?: string | null;
  items: FeePaymentItemRequest[];
}
interface CreateFeeStructureRequest {
  classIds: number[];
  structureName: string;
  fees: FeeAmountRequest[];
}
interface CreateFeeTypeRequest {
  feeName: string;
  chargeFrequency: ChargeFrequency;
}
interface CreateHolidayRequest {
  holidayName: string;
  startDate: DateText;
  endDate?: DateText | null;
}
interface CreateLeaveTypeRequest {
  typeName: string;
  daysPerYear?: number | null;
  needsHrApproval: boolean;
  longLeave: boolean;
  paid: boolean;
}
interface CreateSchoolRoleRequest {
  roleName: string;
}
interface CreateSubjectRequest {
  classIds: number[];
  subjectName: string;
  subjectCode: string;
  department?: string | null;
  teacherId?: number | null;
}
interface FeeAmountRequest {
  feeTypeId: number;
  amount: number;
  dueDate: DateText;
}
interface FeeAssignmentRequest {
  studentIds: number[];
  academicYearId: number;
  feeStructureId: number;
}
interface FeePaymentItemRequest {
  studentFeeId: number;
  amount: number;
}
interface GradeRangeDto {
  grade: string;
  minPercentage: number;
}
interface GuardianRequest {
  id?: number | null;
  guardianName: string;
  relationship: GuardianRelationship;
  mobile: string;
  email?: string | null;
  occupation?: string | null;
  isPrimaryContact?: boolean | null;
}
interface HrmsSettingsRequest {
  weeklyOffs: DayOfWeek[];
  leaveYearStartMonth: number;
}
interface LeaveDecisionRequest {
  decision: LeaveDecision;
  note?: string | null;
}
interface LoginRequest {
  username: string;
  password: string;
}
interface PasswordResetRequest {
  newPassword: string;
}
interface PasswordUpdateRequest {
  currentPassword: string;
  newPassword: string;
}
interface PromotionDecisionRequest {
  studentId: number;
  decision?: PromotionDecision | null;
  nextClassId?: number | null;
}
interface PromotionRequest {
  nextClassId?: number | null;
  lastClass?: boolean | null;
  exceptions?: PromotionDecisionRequest[] | null;
}
interface ReturnPromotionRequest {
  reason: string;
}
interface SaveAttendanceRequest {
  date: DateText;
  entries: SaveAttendanceRequestEntry[];
}
interface SaveAttendanceRequestEntry {
  userId: number;
  status: AttendanceMark;
}
interface SaveExamMarksRequest {
  marks: SaveExamMarksRequestMark[];
}
interface SaveExamMarksRequestMark {
  studentId: number;
  theory?: number | null;
  theoryAbsent?: boolean | null;
  practical?: number | null;
  practicalAbsent?: boolean | null;
  notApplicable?: boolean | null;
}
interface SchoolCreateRequest {
  schoolName: string;
  addressLine1: string;
  addressLine2?: string | null;
  city: string;
  state: string;
  country: string;
  pincode: string;
  contactPerson: string;
  contactNumber: string;
  email: string;
  website?: string | null;
  board: string;
  schoolPackage: string;
  activationStartDate: DateText;
  activationEndDate: DateText;
  status: SchoolStatus;
}
interface SchoolEventRequest {
  heading: string;
  description?: string | null;
  startDate: DateText;
  endDate?: DateText | null;
}
interface SchoolTimingRequest {
  startTime: TimeText;
  endTime: TimeText;
  periods: SchoolTimingRequestPeriod[];
}
interface SchoolTimingRequestPeriod {
  id?: number | null;
  type: PeriodType;
  name: string;
  startTime: TimeText;
  endTime: TimeText;
}
interface SchoolUpdateRequest {
  schoolName: string;
  addressLine1: string;
  addressLine2?: string | null;
  city: string;
  state: string;
  country: string;
  pincode: string;
  contactPerson: string;
  contactNumber: string;
  email: string;
  website?: string | null;
  board: string;
  schoolPackage: string;
  activationStartDate: DateText;
  activationEndDate: DateText;
  status: SchoolStatus;
}
interface SetExamSubjectsRequest {
  subjects: SetExamSubjectsRequestSubject[];
}
interface SetExamSubjectsRequestSubject {
  subjectId: number;
  theoryMaxMarks?: number | null;
  theoryPassingMarks?: number | null;
  practicalMaxMarks?: number | null;
  practicalPassingMarks?: number | null;
}
interface SetGradesRequest {
  grades: GradeRangeDto[];
}
interface StudentAcademicMappingRequest {
  academicYearId: number;
  classId: number;
  rollNumber?: string | null;
}
interface StudentRegistrationRequest {
  admissionNumber: string;
  admissionDate: DateText;
  firstName: string;
  middleName?: string | null;
  lastName?: string | null;
  gender: Gender;
  dateOfBirth: DateText;
  bloodGroup?: BloodGroup | null;
  mobile?: string | null;
  email?: string | null;
  address?: string | null;
  previousSchoolName?: string | null;
  guardians: GuardianRequest[];
  academicMapping: StudentAcademicMappingRequest;
}
interface StudentStatusRequest {
  status: StudentStatus;
}
interface StudentUpdateRequest {
  admissionNumber: string;
  admissionDate: DateText;
  firstName: string;
  middleName?: string | null;
  lastName?: string | null;
  gender: Gender;
  dateOfBirth: DateText;
  bloodGroup?: BloodGroup | null;
  mobile?: string | null;
  email?: string | null;
  address?: string | null;
  previousSchoolName?: string | null;
  guardians?: GuardianRequest[] | null;
  academicMapping?: StudentAcademicMappingRequest | null;
}
interface SubmitClassAttendanceRequest {
  date: DateText;
  presentStudentIds: number[];
  absentStudentIds: number[];
}
interface TimetableSlotRequest {
  subjectId: number;
  day: DayOfWeek;
  periodId: number;
  room?: string | null;
}
interface UpdateClassRequest {
  className: string;
  sectionName?: string | null;
  room?: string | null;
  displayOrder: number;
  sectionCapacity: number;
  classTeacherId?: number | null;
  status: AcademicRecordStatus;
}
interface UpdateExamRequest {
  examName: string;
  description?: string | null;
  startDate: DateText;
  endDate: DateText;
  classIds?: number[] | null;
}
interface UpdateFeeStructureRequest {
  structureName: string;
  status: FeeRecordStatus;
  fees: FeeAmountRequest[];
  updateUnpaid?: boolean | null;
}
interface UpdateFeeTypeRequest {
  feeName: string;
  chargeFrequency: ChargeFrequency;
  status: FeeRecordStatus;
}
interface UpdateLeaveTypeRequest {
  typeName: string;
  daysPerYear?: number | null;
  needsHrApproval: boolean;
  longLeave: boolean;
  paid: boolean;
  status: LeaveTypeStatus;
}
interface UpdateRoleModulesRequest {
  schoolModuleMappingIds: number[];
}
interface UpdateSchoolModulesRequest {
  moduleIds: number[];
}
interface UpdateSchoolRoleRequest {
  roleName: string;
  status: string;
}
interface UpdateStudentFeeRequest {
  amount: number;
  dueDate: DateText;
  status: StudentFeeStatus;
  note?: string | null;
}
interface UpdateSubjectRequest {
  subjectName: string;
  subjectCode: string;
  department?: string | null;
  teacherId?: number | null;
  status: AcademicRecordStatus;
}
interface UserRegistrationRequest {
  schoolId?: number | null;
  firstName: string;
  lastName: string;
  username: string;
  password: string;
  gender: Gender;
  mobile: string;
  email?: string | null;
  dateOfBirth?: DateText | null;
  address?: string | null;
  employeeCode?: string | null;
  department?: string | null;
  designation?: string | null;
  staffType?: StaffType | null;
  employmentType?: EmploymentType | null;
  joiningDate?: DateText | null;
  relievingDate?: DateText | null;
  reportingManagerId?: number | null;
  employmentStatus?: EmploymentStatus | null;
  emergencyContactName?: string | null;
  emergencyContactNumber?: string | null;
  roleIds?: number[] | null;
}
interface UserUpdateRequest {
  firstName: string;
  lastName: string;
  gender: Gender;
  mobile: string;
  email?: string | null;
  dateOfBirth?: DateText | null;
  address?: string | null;
  employeeCode?: string | null;
  department?: string | null;
  designation?: string | null;
  staffType?: StaffType | null;
  employmentType?: EmploymentType | null;
  joiningDate?: DateText | null;
  relievingDate?: DateText | null;
  reportingManagerId?: number | null;
  employmentStatus?: EmploymentStatus | null;
  emergencyContactName?: string | null;
  emergencyContactNumber?: string | null;
  roleIds?: number[] | null;
}

// Answers
interface AcademicOptionsResponse {
  selectedYearId: number;
  years: AcademicOptionsResponseYearOption[];
  classes: AcademicOptionsResponseClassOption[];
}
interface AcademicOptionsResponseClassOption {
  id: number;
  className: string;
  sectionName: string | null;
}
interface AcademicOptionsResponseYearOption {
  id: number;
  yearName: string;
  status: AcademicYearStatus;
}
interface AcademicSummaryResponse {
  academicYearId: number;
  yearName: string;
  yearStatus: AcademicYearStatus;
  classCount: number;
  sectionCount: number;
  subjectCount: number;
}
interface AcademicYearResponse {
  id: number;
  yearName: string;
  yearLabel: string;
  startDate: DateText;
  endDate: DateText;
  status: AcademicYearStatus;
}
interface AppliedLeaveResponse {
  id: number;
  userId: number;
  leaveType: string;
  startDate: DateText;
  endDate: DateText;
  halfDay: boolean;
  days: number;
  status: LeaveStatus;
}
interface AttendanceSheetResponse {
  date: DateText;
  dayOff: string | null;
  employees: AttendanceSheetResponseEmployee[];
}
interface AttendanceSheetResponseEmployee {
  userId: number;
  employeeCode: string | null;
  employeeName: string;
  department: string | null;
  designation: string | null;
  staffType: StaffType | null;
  status: AttendanceDayStatus;
  leaveType: string | null;
  halfDayLeave: boolean;
}
interface AttendanceTotals {
  workingDays: number;
  presentDays: number;
  absentDays: number;
  leaveDays: number;
  notMarkedDays: number;
}
interface CalendarItemResponse {
  type: CalendarItemType;
  eventId: number | null;
  heading: string;
  description: string | null;
  startDate: DateText;
  endDate: DateText;
}
interface ClassFeeStructuresResponse {
  classId: number;
  className: string;
  sectionName: string | null;
  structures: FeeStructureResponse[];
}
interface ClassPromotionResponse {
  classDetails: ClassTeacherOfResponse;
  classTeacher: TeacherResponse | null;
  nextYear: ClassPromotionResponseNextYear | null;
  status: PromotionStatus | null;
  requestedAt: DateTimeText | null;
  requestedBy: string | null;
  decidedAt: DateTimeText | null;
  decidedBy: string | null;
  note: string | null;
  exam: ClassPromotionResponseExam | null;
  openExams: number;
  canRequest: boolean;
  canApprove: boolean;
  nextClasses: ClassPromotionResponseNextClass[];
  students: ClassPromotionResponseStudent[];
}
interface ClassPromotionResponseExam {
  examId: number;
  examName: string;
  endDate: DateText;
}
interface ClassPromotionResponseNextClass {
  classId: number;
  className: string;
  sectionName: string | null;
  capacity: number;
  students: number;
}
interface ClassPromotionResponseNextYear {
  academicYearId: number;
  yearName: string;
}
interface ClassPromotionResponseStudent {
  studentId: number;
  admissionNumber: string;
  rollNumber: string | null;
  studentName: string;
  examResult: ExamResult | null;
  percentage: number | null;
  decision: PromotionDecision | null;
  nextClassId: number | null;
  newClassId: number | null;
}
interface ClassResultsResponse {
  header: ReportHeaderResponse;
  totalStudents: number;
  passed: number;
  failed: number;
  students: StudentResultResponse[];
}
interface ClassStudentsResponse {
  classDetails: ClassTeacherOfResponse;
  date: DateText;
  dayOff: string | null;
  attendanceSubmitted: boolean;
  students: ClassStudentsResponseStudent[];
}
interface ClassStudentsResponseStudent {
  studentId: number;
  rollNumber: string | null;
  studentName: string;
  status: StudentAttendanceStatus | null;
}
interface ClassTeacherOfResponse {
  classId: number;
  className: string;
  sectionName: string | null;
  academicYearId: number;
  yearName: string;
}
interface ClassTimetableResponse {
  classId: number;
  className: string;
  sectionName: string | null;
  room: string | null;
  academicYearId: number;
  yearName: string;
  classTeacher: TeacherResponse | null;
  canEdit: boolean;
  periods: TimetablePeriodResponse[];
  subjects: ClassTimetableResponseSubject[];
  slots: ClassTimetableResponseSlot[];
}
interface ClassTimetableResponseSlot {
  id: number;
  day: DayOfWeek;
  periodId: number;
  subjectId: number;
  subjectName: string;
  teacher: TeacherResponse | null;
  room: string | null;
}
interface ClassTimetableResponseSubject {
  id: number;
  subjectName: string;
  subjectCode: string;
  teacher: TeacherResponse | null;
}
interface CreateExamResponse {
  id: number;
  message: string;
}
interface CreateFeePaymentResponse {
  receiptNumber: number;
  amount: number;
  message: string;
}
interface CreateSchoolEventResponse {
  id: number;
  message: string;
}
interface EligibleStudentResponse {
  studentId: number;
  admissionNumber: string;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  sectionName: string | null;
  rollNumber: string | null;
  assignmentStatus: FeeAssignmentStatus;
}
interface EmployeeLeaveBalanceResponse {
  userId: number;
  employeeCode: string | null;
  employeeName: string;
  department: string | null;
  designation: string | null;
  staffType: StaffType | null;
  balances: LeaveBalanceResponse[];
}
interface ExamClassResponse {
  examId: number;
  examName: string;
  startDate: DateText;
  endDate: DateText;
  examStatus: ExamStatus;
  classDetails: ClassTeacherOfResponse;
  classTeacher: TeacherResponse | null;
  status: ExamClassStatus;
  lockedAt: DateTimeText | null;
  reopenedAt: DateTimeText | null;
  canSetSubjects: boolean;
  canLock: boolean;
  subjects: ExamClassResponseSubject[];
}
interface ExamClassResponseSubject {
  subjectId: number;
  subjectName: string;
  subjectCode: string;
  teacher: TeacherResponse | null;
  inExam: boolean;
  theoryMaxMarks: number | null;
  theoryPassingMarks: number | null;
  practicalMaxMarks: number | null;
  practicalPassingMarks: number | null;
  students: number;
  entered: number;
  canEnterMarks: boolean;
}
interface ExamMarksResponse {
  examId: number;
  examName: string;
  classDetails: ClassTeacherOfResponse;
  status: ExamClassStatus;
  canEnterMarks: boolean;
  subject: ExamMarksResponseSubject;
  students: ExamMarksResponseStudent[];
}
interface ExamMarksResponseStudent {
  studentId: number;
  rollNumber: string | null;
  studentName: string;
  theory: number | null;
  theoryAbsent: boolean;
  practical: number | null;
  practicalAbsent: boolean;
  notApplicable: boolean;
  complete: boolean;
  savedBy: string | null;
  savedAt: DateTimeText | null;
}
interface ExamMarksResponseSubject {
  subjectId: number;
  subjectName: string;
  subjectCode: string;
  teacher: TeacherResponse | null;
  theoryMaxMarks: number | null;
  theoryPassingMarks: number | null;
  practicalMaxMarks: number | null;
  practicalPassingMarks: number | null;
}
interface ExamProgressResponse {
  id: number;
  examName: string;
  description: string | null;
  startDate: DateText;
  endDate: DateText;
  status: ExamStatus;
  academicYearId: number;
  yearName: string;
  classes: ExamProgressResponseClassProgress[];
}
interface ExamProgressResponseClassProgress {
  classId: number;
  className: string;
  sectionName: string | null;
  classTeacher: TeacherResponse | null;
  status: ExamClassStatus;
  lockedAt: DateTimeText | null;
  students: number;
  subjects: number;
  marksEntered: number;
  marksExpected: number;
}
interface ExamSummaryResponse {
  id: number;
  examName: string;
  description: string | null;
  startDate: DateText;
  endDate: DateText;
  status: ExamStatus;
  totalClasses: number;
  lockedClasses: number;
  myClasses: ExamSummaryResponseMyClass[];
}
interface ExamSummaryResponseMyClass {
  classId: number;
  className: string;
  sectionName: string | null;
  status: ExamClassStatus;
  classTeacher: boolean;
}
interface FeeAmountResponse {
  feeTypeId: number;
  feeName: string;
  chargeFrequency: ChargeFrequency;
  amount: number;
  dueDate: DateText;
}
interface FeeAssignmentResponse {
  totalSelected: number;
  successfullyAssigned: number;
  alreadyAssigned: number;
  message: string;
}
interface FeePaymentResponse {
  id: number;
  receiptNumber: number;
  studentFeeId: number;
  feeName: string;
  chargePeriod: string;
  academicYearId: number;
  yearName: string;
  amount: number;
  paymentDate: DateText;
  paymentMode: PaymentMode;
  referenceNumber: string | null;
}
interface FeeReceiptResponse {
  receiptNumber: number;
  studentId: number;
  admissionNumber: string;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  amount: number;
  feeNames: string;
  paymentDate: DateText;
  paymentMode: PaymentMode;
  referenceNumber: string | null;
}
interface FeeStructureResponse {
  id: number;
  structureName: string;
  status: FeeRecordStatus;
  totalAmount: number;
  fees: FeeAmountResponse[];
}
interface FeeTypeResponse {
  id: number;
  feeName: string;
  chargeFrequency: ChargeFrequency;
  status: FeeRecordStatus;
}
interface GradesResponse {
  academicYearId: number;
  yearName: string;
  grades: GradeRangeDto[];
}
interface HolidayResponse {
  id: number;
  date: DateText;
  holidayName: string;
}
interface HrmsSettingsResponse {
  weeklyOffs: DayOfWeek[];
  leaveYearStartMonth: number;
}
interface LeaveBalanceResponse {
  leaveTypeId: number;
  leaveType: string;
  longLeave: boolean;
  paid: boolean;
  daysPerYear: number | null;
  approvedDays: number;
  pendingDays: number;
  availableDays: number | null;
}
interface LeaveRequestResponse {
  id: number;
  userId: number;
  employeeCode: string | null;
  employeeName: string;
  leaveTypeId: number;
  leaveType: string;
  startDate: DateText;
  endDate: DateText;
  halfDay: boolean;
  days: number;
  reason: string;
  needsHrApproval: boolean;
  status: LeaveStatus;
  managerName: string | null;
  decidedByName: string | null;
  decidedAt: DateTimeText | null;
  decisionNote: string | null;
  appliedAt: DateTimeText;
}
interface LeaveStatusResponse {
  id: number;
  status: LeaveStatus;
  message: string;
}
interface LeaveTypeResponse {
  id: number;
  typeName: string;
  daysPerYear: number | null;
  needsHrApproval: boolean;
  longLeave: boolean;
  paid: boolean;
  status: LeaveTypeStatus;
}
interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserResponse;
}
interface ModuleResponse {
  id: number;
  moduleKey: string;
  moduleName: string;
  status: string;
  description: string | null;
  alwaysIncluded: boolean;
}
interface MonthlyAttendanceResponse {
  userId: number;
  employeeCode: string | null;
  employeeName: string;
  department: string | null;
  designation: string | null;
  staffType: StaffType | null;
  totals: AttendanceTotals;
}
interface MyAttendanceResponse {
  month: MonthText;
  totals: AttendanceTotals;
  days: MyAttendanceResponseDay[];
}
interface MyAttendanceResponseDay {
  date: DateText;
  status: AttendanceDayStatus;
  note: string | null;
  halfDayLeave: boolean;
}
interface MyLeaveBalanceResponse {
  leaveYearStart: DateText | null;
  leaveYearEnd: DateText | null;
  balances: LeaveBalanceResponse[];
}
interface PromotionResponse {
  message: string;
  promoted: number;
  repeated: number;
  left: number;
  passedOut: number;
  withoutDecision: number;
  alreadyInNewYear: number;
}
interface PromotionSummaryResponse {
  classId: number;
  className: string;
  sectionName: string | null;
  classTeacher: TeacherResponse | null;
  status: PromotionStatus | null;
  requestedAt: DateTimeText | null;
  decidedAt: DateTimeText | null;
  students: number;
  alreadyInNewYear: number;
}
interface ReportCardResponse {
  header: ReportHeaderResponse;
  student: StudentResultResponse;
}
interface ReportHeaderResponse {
  school: ReportHeaderResponseSchool;
  examId: number;
  examName: string;
  startDate: DateText;
  endDate: DateText;
  classDetails: ClassTeacherOfResponse;
  classTeacher: TeacherResponse | null;
  lockedAt: DateTimeText | null;
  grades: GradeRangeDto[];
}
interface ReportHeaderResponseSchool {
  schoolName: string;
  board: string;
  addressLine1: string;
  addressLine2: string | null;
  city: string;
  state: string;
  pincode: string;
  contactNumber: string;
}
interface RoleModuleResponse {
  schoolModuleMappingId: number;
  moduleId: number;
  moduleKey: string;
  moduleName: string;
}
interface SaveExamMarksResponse {
  message: string;
  students: number;
  entered: number;
}
interface SchoolClassResponse {
  id: number;
  academicYearId: number;
  className: string;
  sectionName: string | null;
  room: string | null;
  displayOrder: number;
  sectionCapacity: number;
  status: AcademicRecordStatus;
  classTeacher: TeacherResponse | null;
}
interface SchoolModuleResponse {
  id: number;
  schoolId: number;
  moduleId: number;
  moduleKey: string;
  moduleName: string;
  status: string;
}
interface SchoolResponse {
  id: number;
  schoolId: string | null;
  schoolName: string;
  addressLine1: string;
  addressLine2: string | null;
  city: string;
  state: string;
  country: string;
  pincode: string;
  contactPerson: string;
  contactNumber: string;
  email: string | null;
  website: string | null;
  board: string;
  schoolPackage: string;
  activationStartDate: DateText;
  activationEndDate: DateText;
  status: SchoolStatus;
  setupStatus: SchoolSetupStatus;
  createdAt: UtcText;
  updatedAt: UtcText;
}
interface SchoolRoleResponse {
  id: number;
  schoolId: number;
  roleName: string;
  status: string;
  fixedRole: boolean;
  userCount: number;
}
interface SchoolTimingResponse {
  academicYearId: number;
  yearName: string;
  startTime: TimeText;
  endTime: TimeText;
  numberOfPeriods: number;
  periods: TimetablePeriodResponse[];
}
interface StudentDetailsResponse {
  id: number;
  schoolId: number;
  admissionNumber: string;
  admissionDate: DateText;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  gender: Gender;
  dateOfBirth: DateText;
  bloodGroup: BloodGroup | null;
  mobile: string | null;
  email: string | null;
  address: string | null;
  previousSchoolName: string | null;
  status: StudentStatus;
  createdAt: DateTimeText;
  updatedAt: DateTimeText;
  guardians: StudentDetailsResponseGuardian[];
  academicMappings: StudentDetailsResponseAcademicMapping[];
}
interface StudentDetailsResponseAcademicMapping {
  academicYearId: number;
  yearName: string;
  yearStatus: AcademicYearStatus;
  classId: number;
  className: string;
  sectionName: string | null;
  rollNumber: string | null;
  status: StudentRecordStatus;
}
interface StudentDetailsResponseGuardian {
  id: number;
  guardianName: string;
  relationship: GuardianRelationship;
  mobile: string;
  email: string | null;
  occupation: string | null;
  isPrimaryContact: boolean;
}
interface StudentDuesResponse {
  studentId: number;
  admissionNumber: string;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  status: StudentStatus;
  classId: number | null;
  className: string | null;
  sectionName: string | null;
  totalAmount: number;
  paidAmount: number;
  dueAmount: number;
  previousDues: number;
}
interface StudentFeeAccountResponse {
  studentId: number;
  admissionNumber: string;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  totalAmount: number;
  paidAmount: number;
  dueAmount: number;
  previousDues: number;
  fees: StudentFeeResponse[];
  payments: FeePaymentResponse[];
}
interface StudentFeeResponse {
  id: number;
  academicYearId: number;
  yearName: string;
  chargePeriod: string;
  feeStructureId: number;
  feeTypeId: number;
  feeName: string;
  structureAmount: number;
  amount: number;
  paidAmount: number;
  dueAmount: number;
  dueDate: DateText;
  note: string | null;
  status: StudentFeeStatus;
}
interface StudentRegistrationResponse {
  id: number;
  admissionNumber: string;
  message: string;
}
interface StudentResultResponse {
  studentId: number;
  admissionNumber: string;
  rollNumber: string | null;
  studentName: string;
  gender: Gender;
  dateOfBirth: DateText;
  guardianName: string | null;
  subjects: StudentResultResponseSubject[];
  totalMarks: number | null;
  totalMaxMarks: number | null;
  percentage: number | null;
  grade: string | null;
  result: ExamResult;
}
interface StudentResultResponsePart {
  marks: number | null;
  absent: boolean;
  maxMarks: number;
  passingMarks: number;
}
interface StudentResultResponseSubject {
  subjectId: number;
  subjectName: string;
  subjectCode: string;
  theory: StudentResultResponsePart | null;
  practical: StudentResultResponsePart | null;
  marks: number | null;
  maxMarks: number | null;
  percentage: number | null;
  grade: string | null;
  result: ExamResult;
}
interface StudentSummaryResponse {
  id: number;
  admissionNumber: string;
  admissionDate: DateText;
  firstName: string;
  middleName: string | null;
  lastName: string | null;
  gender: Gender;
  status: StudentStatus;
  academicYearId: number | null;
  classId: number | null;
  className: string | null;
  sectionName: string | null;
  rollNumber: string | null;
  guardianName: string | null;
  guardianMobile: string | null;
}
interface SubjectResponse {
  id: number;
  classId: number;
  className: string;
  sectionName: string | null;
  subjectName: string;
  subjectCode: string;
  department: string | null;
  status: AcademicRecordStatus;
  teacher: TeacherResponse | null;
}
interface SubmitClassAttendanceResponse {
  message: string;
  classId: number;
  date: DateText;
  presentCount: number;
  absentCount: number;
}
interface TeacherOptionResponse {
  id: number;
  employeeCode: string | null;
  firstName: string;
  lastName: string;
  department: string | null;
}
interface TeacherResponse {
  id: number;
  employeeCode: string | null;
  firstName: string;
  lastName: string;
  active: boolean;
}
interface TeacherTimetableResponse {
  teacher: TeacherResponse;
  academicYearId: number;
  yearName: string;
  periods: TimetablePeriodResponse[];
  slots: TeacherTimetableResponseSlot[];
}
interface TeacherTimetableResponseSlot {
  id: number;
  day: DayOfWeek;
  periodId: number;
  subjectId: number;
  subjectName: string;
  classId: number;
  className: string;
  sectionName: string | null;
  room: string | null;
}
interface TimetablePeriodResponse {
  id: number;
  type: PeriodType;
  name: string;
  startTime: TimeText;
  endTime: TimeText;
}
interface UserDetailsResponse {
  id: number;
  schoolId: number;
  firstName: string;
  lastName: string;
  username: string;
  email: string | null;
  mobile: string | null;
  gender: Gender;
  dateOfBirth: DateText | null;
  address: string | null;
  employeeCode: string | null;
  department: string | null;
  designation: string | null;
  staffType: StaffType | null;
  employmentType: EmploymentType | null;
  joiningDate: DateText | null;
  relievingDate: DateText | null;
  reportingManagerId: number | null;
  employmentStatus: EmploymentStatus | null;
  emergencyContactName: string | null;
  emergencyContactNumber: string | null;
  status: UserStatus;
  lastLogin: DateTimeText | null;
  roles: UserRoleResponse[];
  createdBy: number | null;
  createdAt: DateTimeText;
  modifiedBy: number | null;
  updatedAt: DateTimeText;
}
interface UserProfileResponse {
  id: number;
  username: string;
  firstName: string;
  lastName: string;
  email: string | null;
  mobile: string | null;
  schoolId: number | null;
  schoolName: string | null;
  itAdmin: boolean;
  mustChangePassword: boolean;
  manager: boolean;
  hrmsEnabled: boolean;
  attendanceEnabled: boolean;
  timetableEnabled: boolean;
  examinationEnabled: boolean;
  classTeacher: boolean;
  classTeacherOf: ClassTeacherOfResponse[];
  supervisor: UserProfileResponseSupervisor | null;
  roles: UserProfileResponseRole[];
  modules: UserProfileResponseModule[];
}
interface UserProfileResponseModule {
  moduleKey: string;
  moduleName: string;
}
interface UserProfileResponseRole {
  id: number;
  roleName: string;
}
interface UserProfileResponseSupervisor {
  id: number;
  employeeCode: string | null;
  firstName: string;
  lastName: string;
  department: string | null;
  designation: string | null;
}
interface UserResponse {
  id: number;
  schoolId: number | null;
  firstName: string;
  lastName: string;
  username: string;
  email: string | null;
  mobile: string | null;
  status: UserStatus;
  lastLogin: DateTimeText | null;
  createdBy: number | null;
  modifiedBy: number | null;
  createdAt: DateTimeText;
  updatedAt: DateTimeText;
}
interface UserRoleResponse {
  id: number;
  roleName: string;
  status: string;
  fixedRole: boolean;
}
interface UserSummaryResponse {
  id: number;
  schoolId: number;
  employeeCode: string | null;
  firstName: string;
  lastName: string;
  username: string;
  email: string | null;
  mobile: string | null;
  gender: Gender;
  department: string | null;
  designation: string | null;
  staffType: StaffType | null;
  employmentType: EmploymentType | null;
  employmentStatus: EmploymentStatus | null;
  joiningDate: DateText | null;
  reportingManagerId: number | null;
  status: UserStatus;
  lastLogin: DateTimeText | null;
  roles: UserRoleResponse[];
}
```

## 24. Known behaviour that can surprise

- A date with a time, such as `2014-05-01T18:30:00Z`, is accepted and the time is cut off. In India that is the wrong day. Send
  only the date.
- A name that has only invisible characters, such as a no-break space from Word, is accepted. Trim it in the UI:
  `value.replace(/[\s\u00A0\u200B]+/g, " ").trim()`.
- When HR changes the weekly offs, leaves that were already requested keep their number of days.
- `Gender` also has `NOT_SPECIFIED`. It is only in old data. A form offers `MALE`, `FEMALE` and `OTHER`; the fourth answers 400.
- Text is saved and sent back as it was typed, also `<script>`. Show it as text, never as HTML.

## 25. Checklist for every screen

- [ ] The menu and the buttons follow section 7, and a 403 is still handled
- [ ] The save button is off while a request is running
- [ ] Errors of fields are at the fields, and all other keys of `errors` are above the form
- [ ] A 409 keeps what the user typed. "Please confirm" opens a question
- [ ] Empty list, loading and error are three different views
- [ ] An archived year has no edit buttons
- [ ] An update sends all fields back, also those that the form does not show
- [ ] After a call that answers only a `message`, the list is loaded again
- [ ] Dates are sent as `YYYY-MM-DD`, never with `toISOString()`
