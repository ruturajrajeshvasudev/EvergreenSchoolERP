# Student registration API

Students, their guardians, and their class in each academic year.

All paths start with `/api/v1/students/school/{schoolId}`. `schoolId` is the `id`
(primary key) of the school.

| Action | Call |
|---|---|
| Register a student | `POST /` (without the last slash) |
| Students of the school, page by page | `GET ?page=0&size=20` |
| One student | `GET /{studentId}` |
| Update details, guardians or class | `PUT /{studentId}` |
| Change the status | `PATCH /{studentId}/status` |

- **Who:** the IT admin, and every role with the `STUDENT_MGMT` module. A role has a module
  completely, so it can view, register and edit all students of the school.
- **Which school:** another school's ID in the URL answers 403. A student, year or class of
  another school answers 404.

## Set up once

1. Back up the database and run the script, then start the new version:
   `mysql -u root -p evergreen_school < db/migrations/008_student_registration.sql`
   Then run `009_fee_management.sql`, `010_classes_and_subjects.sql` and `011_class_teacher.sql`.
2. The school needs the `STUDENT_MGMT` module, a role that has it, an academic year, and a
   class (see [academic-management-api.md](academic-management-api.md)).

The dropdowns come from `GET /api/v1/academics/school/{schoolId}/options`, which is open to
roles with `STUDENT_MGMT`. `classId` is one class and section: Class 5 A and Class 5 B have
different IDs, so there is no `sectionId`.

## Fixed values

| Field | Values |
|---|---|
| `gender` | `MALE`, `FEMALE`, `OTHER` |
| `bloodGroup` | `A_POSITIVE`, `A_NEGATIVE`, `B_POSITIVE`, `B_NEGATIVE`, `AB_POSITIVE`, `AB_NEGATIVE`, `O_POSITIVE`, `O_NEGATIVE` |
| `relationship` | `FATHER`, `MOTHER`, `GRANDPARENT`, `SIBLING`, `RELATIVE`, `LEGAL_GUARDIAN`, `OTHER` |
| Student `status` | `ACTIVE`, `INACTIVE`, `TRANSFERRED`, `PASSED_OUT` |

For the examples:

```bash
BASE=http://localhost:8081/api/v1/students/school/14
TOKEN=<accessToken from the login>
```

## Register

Saves the student, the guardians and the class in one transaction: all or nothing. The new
student is `ACTIVE`.

Mandatory: `admissionNumber`, `admissionDate`, `firstName`, `gender`, `dateOfBirth`, 1 to 5
`guardians` (each with `guardianName`, `relationship` and `mobile`, and exactly one with
`isPrimaryContact: true`), and `academicMapping` with the year and class.
`rollNumber` can be given later.

```bash
curl -X POST "$BASE" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{
    "admissionNumber": "ADM-2026-001",
    "admissionDate": "2026-04-01",
    "firstName": "Asha",
    "middleName": "Suresh",
    "lastName": "Patil",
    "gender": "FEMALE",
    "dateOfBirth": "2015-06-12",
    "bloodGroup": "B_POSITIVE",
    "mobile": null,
    "email": null,
    "address": "12 MG Road, Pune",
    "previousSchoolName": "Sunrise School",
    "guardians": [
      { "guardianName": "Suresh Patil", "relationship": "FATHER", "mobile": "9876543210",
        "email": "suresh@example.com", "occupation": "Engineer", "isPrimaryContact": true },
      { "guardianName": "Meena Patil", "relationship": "MOTHER", "mobile": "9876543211",
        "isPrimaryContact": false }
    ],
    "academicMapping": { "academicYearId": 1, "classId": 5, "rollNumber": "12" }
  }'
```

`201 Created`

```json
{ "id": 101, "admissionNumber": "ADM-2026-001", "message": "Student registered successfully." }
```

## Get one student

```bash
curl "$BASE/101" -H "Authorization: Bearer $TOKEN"
```

`200 OK`. `guardians` has the active ones, the primary contact first. `academicMappings` has
every academic year of the student, the newest first.

```json
{
  "id": 101,
  "schoolId": 14,
  "admissionNumber": "ADM-2026-001",
  "admissionDate": "2026-04-01",
  "firstName": "Asha",
  "middleName": "Suresh",
  "lastName": "Patil",
  "gender": "FEMALE",
  "dateOfBirth": "2015-06-12",
  "bloodGroup": "B_POSITIVE",
  "mobile": null,
  "email": null,
  "address": "12 MG Road, Pune",
  "previousSchoolName": "Sunrise School",
  "status": "ACTIVE",
  "createdAt": "2026-12-27T14:31:48.993746",
  "updatedAt": "2026-12-27T14:31:48.993746",
  "guardians": [
    { "id": 201, "guardianName": "Suresh Patil", "relationship": "FATHER",
      "mobile": "9876543210", "email": "suresh@example.com", "occupation": "Engineer",
      "isPrimaryContact": true },
    { "id": 202, "guardianName": "Meena Patil", "relationship": "MOTHER",
      "mobile": "9876543211", "email": null, "occupation": null, "isPrimaryContact": false }
  ],
  "academicMappings": [
    { "academicYearId": 1, "yearName": "2026-2027", "yearStatus": "CURRENT",
      "classId": 5, "className": "Class 5", "sectionName": "A",
      "rollNumber": "12", "status": "ACTIVE" }
  ]
}
```

## Students of a school

```bash
curl "$BASE?page=0&size=20" -H "Authorization: Bearer $TOKEN"
curl "$BASE?classId=5&status=ACTIVE&search=asha" -H "Authorization: Bearer $TOKEN"
```

All filters are optional. The newest student comes first, `size` is at most 100, and `search`
looks in the name and the admission number.

- Without `yearId`: all students, with their class in the current year. The class is `null`
  for a student who is not in the current year.
- With `yearId`: only the students of that year. Send it with a `classId` of
  another year than the current one.

`200 OK` (Spring's other page fields are left out here)

```json
{
  "content": [
    { "id": 101, "admissionNumber": "ADM-2026-001", "admissionDate": "2026-04-01",
      "firstName": "Asha", "middleName": "Suresh", "lastName": "Patil", "gender": "FEMALE",
      "status": "ACTIVE", "academicYearId": 1, "classId": 5, "className": "Class 5",
      "sectionName": "A", "rollNumber": "12",
      "guardianName": "Suresh Patil", "guardianMobile": "9876543210" }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

## Update

Send all details of the student: an optional one that is left out becomes empty. `guardians`
and `academicMapping` can be left out, and then stay as they are.

- **Guardians:** send the full list. With `id` the guardian is changed, without `id` a new one
  is added, and an active guardian who is not in the list becomes `INACTIVE`.
- **Class:** corrects the class and roll number of that academic year. If the student
  is not in that year yet, they are added to it, for example to the next year.
  An archived year cannot be changed, so leave `academicMapping` out then.

```bash
curl -X PUT "$BASE/101" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{
    "admissionNumber": "ADM-2026-001",
    "admissionDate": "2026-04-01",
    "firstName": "Asha",
    "middleName": "Suresh",
    "lastName": "Patil",
    "gender": "FEMALE",
    "dateOfBirth": "2015-06-12",
    "bloodGroup": "B_POSITIVE",
    "address": "15 FC Road, Pune",
    "previousSchoolName": "Sunrise School",
    "guardians": [
      { "id": 201, "guardianName": "Suresh Patil", "relationship": "FATHER",
        "mobile": "9876500000", "occupation": "Engineer", "isPrimaryContact": true },
      { "guardianName": "Vijay Patil", "relationship": "RELATIVE", "mobile": "9876543212" }
    ],
    "academicMapping": { "academicYearId": 1, "classId": 6, "rollNumber": "7" }
  }'
```

`200 OK`

```json
{ "message": "Student updated successfully." }
```

## Change the status

```bash
curl -X PATCH "$BASE/101/status" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "status": "TRANSFERRED" }'
```

`200 OK`

```json
{ "message": "Student status updated successfully." }
```

Any status can be changed to any other. The student keeps the class and roll number. Nothing is
ever deleted.

## Errors

Every error has a `message`. Validation errors also list each field under `errors`:

```json
{
  "title": "Validation Failed",
  "status": 400,
  "detail": "Please check the values you entered.",
  "message": "Please check the values you entered.",
  "errors": { "guardians[0].mobile": "Guardian mobile number is required." }
}
```

| Code | When |
|---|---|
| 400 | A value is missing or invalid, not exactly one primary contact, or a guardian ID that is not an active guardian of this student |
| 401 | Not logged in |
| 403 | The role does not have the module, or it is another school |
| 404 | The student or academic year was not found, or the class is not in that year |
| 409 | The admission number is used in this school, the roll number is used in this class, the class is inactive, or the year is archived |

## For later modules

- `students.status` says whether a student is still in the school. `student_academic_mapping.status`
  is `ACTIVE` when it is saved, and no API changes it yet.
- The section capacity is not checked.
- The change of academic year copies classes, subjects, teachers and fee structures, but no students. Until
  there is an API for a whole class, each student is added to the new year with the update.
