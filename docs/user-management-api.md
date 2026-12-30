# User management API

Every call needs `Authorization: Bearer <accessToken>`.

| Action | Call | Who may do it |
|---|---|---|
| Create, or reactivate a deleted user | `POST /api/v1/users` | IT admin, `USER_MANAGEMENT` module |
| My profile: name, roles and modules | `GET /api/v1/users/me` | Every logged-in user |
| Get one user | `GET /api/v1/users/{id}` | IT admin, `USER_MANAGEMENT` or `HRMS` module |
| Get the users of a school | `GET /api/v1/users/school/{schoolId}?page=0&size=20` | IT admin, `USER_MANAGEMENT` or `HRMS` module |
| Update a user and their roles | `PUT /api/v1/users/{id}` | IT admin, `USER_MANAGEMENT` module |
| Change own password | `PUT /api/v1/users/me/password` | Every logged-in user |
| Set the password of somebody else | `PUT /api/v1/users/{id}/password` | IT admin, `USER_MANAGEMENT` module |
| Block | `PATCH /api/v1/users/{id}/block` | IT admin, `USER_MANAGEMENT` module |
| Unblock | `PATCH /api/v1/users/{id}/unblock` | IT admin, `USER_MANAGEMENT` module |
| Delete (soft delete) | `DELETE /api/v1/users/{id}` | IT admin, `USER_MANAGEMENT` module |

A school user only ever reaches their own school. A user ID of another school
answers 404, and another school's ID answers 403.

`schoolId` is always the `id` (primary key) of the school, a number. The only exception
is `GET /api/v1/schools`: there `id` is the primary key, and `schoolId` is the optional
code of the school, which links nothing and can be empty.

## Set up once

1. Back up the database and run the migration:
   `mysql -u root -p evergreen_school < db/migrations/001_user_management.sql`
2. Run `db/migrations/002_school_setup.sql` the same way. The IT admin then records which
   modules a school has purchased with `PUT /api/v1/school-modules/{schoolId}`:
   `{ "moduleIds": [1, 4] }`. The IDs come from `GET /api/v1/modules`.
3. Run 003 and 004 the same way. Then stop the backend and run
   `db/migrations/005_school_primary_key.sql`, and then 006 for HRMS (docs/hrms-api.md).
   For schools that already exist, run 007 and then its line
   `CALL set_super_admin(<school id>, <user id of the head>);` for each school.
4. Select that module for a role with `PUT /api/v1/school-roles/{roleId}/modules`:
   `{ "schoolModuleMappingIds": [4, 5] }`. The IDs come from
   `GET /api/v1/school-modules/{schoolId}`. A selected module gives full access, and
   one that is left out is removed from the role.

Access tokens made before the update keep working until they expire.

## My profile

`GET /api/v1/users/me`. Call it after login and build the menu from `modules`.
A module gives full access to its data. A user has at most one role.
The IT admin has `itAdmin: true`, no roles, and every
active module. `manager` is true for somebody with a team, who can decide leave requests.
`supervisor` is the person stored in `users.reporting_manager_id`. It is null for the Super
Admin and the IT admin, and when nobody is stored or that person was deleted.
`hrmsEnabled` is true when the school has purchased HRMS: show every employee their own leave
and attendance. Only `HRMS` in `modules` makes somebody HR. See docs/hrms-api.md.
`classTeacher` is true for the class teacher of at least one class of the current year, and
`classTeacherOf` lists those classes. `attendanceEnabled` is true when the school has purchased
`ATTENDANCE`. Show the student attendance when `classTeacher` and `attendanceEnabled` are both
true; no role is needed. See docs/student-attendance-api.md.
`timetableEnabled` is true when the school has purchased `TIMETABLE_MGMT`: show the timetables to
every employee. See docs/timetable-api.md.
`examinationEnabled` is true when the school has purchased `EXAMINATION`: show the exams to every
employee. See docs/examination-api.md.

```json
{
  "id": 3,
  "username": "neha.shah",
  "firstName": "Neha",
  "lastName": "Shah",
  "email": null,
  "mobile": "9876543212",
  "schoolId": 14,
  "schoolName": "Green Valley School",
  "itAdmin": false,
  "manager": true,
  "hrmsEnabled": true,
  "attendanceEnabled": true,
  "timetableEnabled": true,
  "examinationEnabled": true,
  "classTeacher": true,
  "classTeacherOf": [
    {
      "classId": 12,
      "className": "Class 10",
      "sectionName": "A",
      "academicYearId": 1,
      "yearName": "2026-2027"
    }
  ],
  "supervisor": {
    "id": 2,
    "employeeCode": "EMP-001",
    "firstName": "Asha",
    "lastName": "Rao",
    "department": "Administration",
    "designation": "Principal"
  },
  "roles": [{ "id": 4, "roleName": "HR" }],
  "modules": [
    { "moduleKey": "ROLE_MANAGEMENT", "moduleName": "Roles and Responsibilities" },
    { "moduleKey": "STUDENT", "moduleName": "Student" }
  ]
}
```

## The Super Admin role

`Super Admin` is the one fixed role. The head of the school, for example the principal,
has it. All other roles are made by the school.

- The backend makes it together with the school. Schools from before got it with
  `db/migrations/018_module_details_and_default_role.sql`.
- It cannot be renamed or made inactive, and no other role can take its name (409).
- Only the IT admin can select its modules, give or remove this role, or change, block,
  unblock or delete a user who has it (403).
- A Super Admin has no supervisor.

## Create the head of a school (IT admin)

Send the ID of the Super Admin role and no `reportingManagerId`. The earlier field
`topLevelAdmin` is gone. It is ignored if the UI still sends it.

`POST /api/v1/users`

```json
{
  "schoolId": 14,
  "firstName": "Asha",
  "lastName": "Rao",
  "username": "asha.rao",
  "password": "Password@12345",
  "gender": "FEMALE",
  "mobile": "9876543210",
  "roleIds": [1]
}
```

## Create an employee

`schoolId` can be left out by school users. Mandatory: `firstName`, `lastName`,
`username`, `password` (12 to 72 characters), `gender` and `mobile`.

`reportingManagerId` is the supervisor, an active user of the same school. If it is left
out, the backend stores the Super Admin of the school. If the school has several, it is
the one who creates the user, otherwise the one with the lowest ID.

`POST /api/v1/users`

```json
{
  "firstName": "Ravi",
  "lastName": "Kumar",
  "username": "ravi.kumar",
  "password": "Password@12345",
  "gender": "MALE",
  "mobile": "9876543211",
  "email": "ravi@example.com",
  "dateOfBirth": "1990-05-01",
  "address": "12 MG Road, Pune",
  "employeeCode": "EMP-102",
  "department": "Science",
  "designation": "Maths Teacher",
  "staffType": "TEACHING",
  "employmentType": "FULL_TIME",
  "joiningDate": "2026-06-01",
  "relievingDate": null,
  "reportingManagerId": 2,
  "employmentStatus": "ACTIVE",
  "emergencyContactName": "Meena Kumar",
  "emergencyContactNumber": "9876500000",
  "roleIds": [2]
}
```

`201 Created`, with a `Location` header. If the username belongs to a deleted
user of the same school, that user is reactivated with the new details and the
answer is `200 OK`.

```json
{
  "id": 4,
  "schoolId": 14,
  "firstName": "Ravi",
  "lastName": "Kumar",
  "username": "ravi.kumar",
  "email": "ravi@example.com",
  "mobile": "9876543211",
  "gender": "MALE",
  "dateOfBirth": "1990-05-01",
  "address": "12 MG Road, Pune",
  "employeeCode": "EMP-102",
  "department": "Science",
  "designation": "Maths Teacher",
  "staffType": "TEACHING",
  "employmentType": "FULL_TIME",
  "joiningDate": "2026-06-01",
  "relievingDate": null,
  "reportingManagerId": 2,
  "employmentStatus": "ACTIVE",
  "emergencyContactName": "Meena Kumar",
  "emergencyContactNumber": "9876500000",
  "status": "ACTIVE",
  "lastLogin": null,
  "roles": [
    { "id": 3, "roleName": "Teacher", "status": "ACTIVE" },
    { "id": 2, "roleName": "Viewer", "status": "ACTIVE" }
  ],
  "createdBy": 2,
  "createdAt": "2026-12-26T11:56:18.01761",
  "modifiedBy": 2,
  "updatedAt": "2026-12-26T11:56:18.022396"
}
```

`GET /api/v1/users/{id}` and `PUT /api/v1/users/{id}` answer with the same body.

Allowed values:

- `gender`: `MALE`, `FEMALE`, `OTHER`
- `staffType`: `TEACHING`, `NON_TEACHING`, or left out
- `employmentType`: `FULL_TIME`, `PART_TIME`, `CONTRACT`, `TEMPORARY`, `INTERN`
- `employmentStatus`: `ACTIVE`, `ON_LEAVE`, `NOTICE_PERIOD`, `RESIGNED`, `TERMINATED`, `RETIRED`

## Get the users of a school

`GET /api/v1/users/school/14?page=0&size=20`

Active and blocked users, newest first, at most 100 on a page. Address, date of
birth and emergency contact are only in the details of one user.

```json
{
  "content": [
    {
      "id": 4,
      "schoolId": 14,
      "employeeCode": "EMP-102",
      "firstName": "Ravi",
      "lastName": "Kumar",
      "username": "ravi.kumar",
      "email": "ravi@example.com",
      "mobile": "9876543211",
      "gender": "MALE",
      "department": "Science",
      "designation": "Maths Teacher",
      "staffType": "TEACHING",
      "employmentType": "FULL_TIME",
      "employmentStatus": "ACTIVE",
      "joiningDate": "2026-06-01",
      "reportingManagerId": 2,
      "status": "ACTIVE",
      "lastLogin": null,
      "roles": [{ "id": 3, "roleName": "Teacher", "status": "ACTIVE" }]
    }
  ],
  "number": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

(Shortened: the page also has Spring's other paging fields.)

## Update a user

`PUT /api/v1/users/4` takes the same fields as create, without `schoolId`,
`username` and `password`, which cannot be changed here. It replaces the profile,
so an optional field that is left out becomes empty. The exceptions:

- `employmentStatus` left out: stays as it is.
- `reportingManagerId` left out: the supervisor stays as it is. If there was none, the
  Super Admin is stored.
- `roleIds` left out: the role stays as it is. `[]` takes it away. A person has only
  one role, so a list with more than one answers 400.
- Nobody can change their own role.

```json
{
  "firstName": "Ravi",
  "lastName": "Kumar",
  "gender": "MALE",
  "mobile": "9876543211",
  "department": "Mathematics",
  "reportingManagerId": 2,
  "roleIds": [3]
}
```

## Change own password

`PUT /api/v1/users/me/password`

```json
{ "currentPassword": "Password@12345", "newPassword": "NewPassword@6789" }
```

```json
{ "message": "Password changed successfully. Please log in again." }
```

## Set the password of somebody else

`PUT /api/v1/users/4/password`, for a forgotten password. The person is logged out everywhere.
Only the IT admin can do this for the Super Admin. For your own account use the call above.

```json
{ "newPassword": "NewPassword@6789" }
```

```json
{ "message": "Password set successfully." }
```

## Temporary passwords

A password that somebody else set, when creating the user or with the call above, is temporary
(`users.must_change_password`, from `db/migrations/019_temporary_password.sql`). The user can log in,
but every call except their profile, changing the password and the logout answers 403
"Please choose your own password first." Changing the own password ends this.

## Block, unblock, delete

`PATCH /api/v1/users/4/block` answers `{ "message": "User blocked successfully." }`,
`PATCH /api/v1/users/4/unblock` answers `{ "message": "User unblocked successfully." }`,
and `DELETE /api/v1/users/4` answers `204 No Content`. Block and delete log the
user out at once.

## Errors

Every error has a `message`. Validation errors also name the fields:

```json
{
  "title": "Validation Failed",
  "status": 400,
  "detail": "Please check the values you entered.",
  "message": "Please check the values you entered.",
  "errors": { "mobile": "Mobile number is required." }
}
```

| Status | Example message |
|---|---|
| 400 | One or more selected roles are inactive or do not belong to this school. |
| 400 | The reporting manager must be an active user of this school. |
| 400 | A user cannot report to themselves or to someone who reports to them. |
| 400 | Invalid value for gender. Allowed values: [...] |
| 400 | The Super Admin cannot have a supervisor. |
| 401 | Unauthorized |
| 403 | Access denied |
| 403 | You cannot change your own roles. |
| 403 | Only the IT admin can give or remove the Super Admin role. |
| 403 | Only the IT admin can block, unblock or delete the Super Admin. |
| 404 | User not found. |
| 409 | This school has no active Super Admin user yet. Please create the Super Admin first, or select a supervisor. |
| 409 | The first role of a school must be Super Admin. Please create the Super Admin role first. |
| 409 | 2 people have this role. Take it away from them first, then make it inactive. |
| 409 | Super Admin is a fixed role. It cannot be renamed or made inactive, and no other role can take its name. |
| 409 | Username already exists. |
| 409 | This user already exists and is blocked. Please unblock the user. |
| 409 | Username is unavailable. (it belongs to another school) |
