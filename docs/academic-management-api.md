# Academic management API

Academic years or semesters, classes with their sections, and subjects with their teachers.
Every call needs `Authorization: Bearer <accessToken>`.

All paths start with `/api/v1/academics/school/{schoolId}`. `schoolId` is the `id`
(primary key) of the school.

| Action | Call |
|---|---|
| All academic years | `GET /years` |
| Counts for the cards | `GET /summary?yearId=` |
| Year and class dropdowns | `GET /options?yearId=` |
| Classes and sections of a year | `GET /classes?yearId=` |
| Add a class, or one section of it | `POST /classes` |
| Edit it, or make it inactive | `PUT /classes/{classId}` |
| Add or change only the class teacher | `PATCH /classes/{classId}/class-teacher` |
| Subjects and teachers of a year | `GET /subjects?yearId=` |
| Add a subject to one or more classes | `POST /subjects` |
| Edit a subject, change its teacher, or make it inactive | `PUT /subjects/{subjectId}` |
| Add or change only the teacher of a subject | `PATCH /subjects/{subjectId}/teacher` |
| All subjects of one teacher this year | `GET /subjects/teachers/{teacherId}` |
| Staff who can be selected as teacher or class teacher | `GET /subjects/teachers` |
| What I teach this year | `GET /subjects/mine` |

## How it is stored

Two tables hold the mapping. Every ID is the primary key of the other table.

| school_classes.id | school_id | academic_year_id | class_name | section_name | class_teacher_id |
|---|---|---|---|---|---|
| 5 | 14 | 1 | Class 5 | A | 21 |
| 6 | 14 | 1 | Class 5 | B | 22 |
| 7 | 14 | 1 | Nursery | NULL (only one section) | NULL (none yet) |

| subjects.id | school_id | class_id | subject_name | subject_code | teacher_id |
|---|---|---|---|---|---|
| 31 | 14 | 5 | Mathematics | MAT-100 | 21 |
| 32 | 14 | 6 | Mathematics | MAT-100 | 22 |

So `classId` means one class and section everywhere: for students, fees and subjects. There
is no `sectionId` any more.

- **Who:** the IT admin, and roles with the `ACADEMIC_MGMT` module. `/options` is also
  open to roles with `STUDENT_MGMT`, `ATTENDANCE` or `FEE_MGMT`, and `/subjects/mine` to every
  employee of the school, also without a role.
- **Which school:** another school's ID answers 403. The ID of another school's year,
  class, subject or teacher answers 404.
- **Which year:** without `yearId`, the current one is used.
- **Lists are not paged.** Each returns the whole year, inactive rows included. Search and
  paging are done in the UI.

## Set up once

1. Back up the database and run the migration:
   `mysql -u root -p evergreen_school < db/migrations/003_academic_management.sql`,
   then the others up to `011_class_teacher.sql` the same way, in order.
2. Record the module for each school that has it, then select it for a role with
   `PUT /api/v1/school-roles/{roleId}/modules`:

```sql
INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'ACADEMIC_MGMT';
```

3. Add the school's first academic year:

```sql
CALL prepare_academic_year(14, '2026-2027', '2026-27',
                           '2026-04-01', '2027-03-31', NULL);
CALL switch_academic_year(14, '2026-2027');
```

## Change of year or semester (by hand, no API)

`prepare_academic_year` adds the next one as UPCOMING and copies the active classes
with their sections, class teachers, subjects, teachers and fee structures of the current one. A
teacher who was blocked or deleted is not copied: the class or subject then has none. It can be edited straight away.
`switch_academic_year` archives the current one and makes the new one CURRENT. An archived
year can be read but not changed.

The value after the name is the year label. Both semesters of a college year get the same
one, so that yearly fees and results can combine them later.

A college adds each semester as its own row. The last value names what to copy from,
so an odd semester copies the previous odd semester:

```sql
CALL prepare_academic_year(14, '2027-28 Odd Semester', '2027-28',
                           '2027-07-01', '2027-12-31', '2026-27 Odd Semester');
CALL switch_academic_year(14, '2027-28 Odd Semester');
```

If something is wrong, both stop with a message and change nothing.

## Years

`GET /years`

```json
[
  { "id": 1, "yearName": "2025-2026", "yearLabel": "2025-26",
    "startDate": "2025-04-01", "endDate": "2026-03-31", "status": "CURRENT" }
]
```

`GET /summary`

```json
{ "academicYearId": 1, "yearName": "2025-2026", "yearStatus": "CURRENT",
  "classCount": 12, "sectionCount": 24, "subjectCount": 8 }
```

Class 5 A and Class 5 B count as one class and two sections, and Mathematics in both as one
subject.

`GET /options` (active classes only)

```json
{
  "selectedYearId": 1,
  "years": [{ "id": 1, "yearName": "2025-2026", "status": "CURRENT" }],
  "classes": [
    { "id": 5, "className": "Class 5", "sectionName": "A" },
    { "id": 6, "className": "Class 5", "sectionName": "B" }
  ]
}
```

## Classes

`POST /classes` adds one row and answers 201 with a message. A class with three sections needs
three calls. Leave `sectionName` out when the class has only one section. `room` and
`classTeacherId` are optional.
`displayOrder` keeps Class 10 after Class 2.

```json
{ "academicYearId": 1, "className": "Class 5", "sectionName": "A", "room": "Room 109",
  "displayOrder": 5, "sectionCapacity": 40, "classTeacherId": 21 }
```

- Class name and section name together are unique in the year.
- A class has either one row without a section, or a section name in every row. To divide
  Nursery later, first give the existing row the section name A, then add B.

`PUT /classes/{classId}` takes the same fields without the year, and `status` (`ACTIVE` or
`INACTIVE`). It changes this one row: to rename Class 5, change each of its sections. Always send
`classTeacherId`: without it the class has no class teacher.

```json
{ "className": "Class 5", "sectionName": "A", "room": "Room 110", "displayOrder": 5,
  "sectionCapacity": 45, "classTeacherId": 22, "status": "ACTIVE" }
```

`PATCH /classes/{classId}/class-teacher` sets only the class teacher, and nothing else of the
class. If the class has one already, the new one takes over. To remove the class teacher, use the
`PUT` above without `classTeacherId`.

```bash
curl -X PATCH "http://localhost:8081/api/v1/academics/school/14/classes/5/class-teacher" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "teacherId": 22 }'
```

```json
{ "message": "Class teacher added successfully." }
```

`GET /classes`

```json
[
  { "id": 5, "academicYearId": 1, "className": "Class 5", "sectionName": "A", "room": "Room 110",
    "displayOrder": 5, "sectionCapacity": 45, "status": "ACTIVE",
    "classTeacher": { "id": 22, "employeeCode": "T-2", "firstName": "Ravi", "lastName": "Shah", "active": true } }
]
```

`classTeacher` is `null` when there is none yet.

- **Who can be a class teacher:** the same staff as for subjects, from `GET /subjects/teachers`.
  They do not have to teach a subject in that class.
- **One class teacher per class and section.** The same person can be the class teacher of
  several classes.
- **A class teacher leaves:** they stay on the class with `"active": false` until another one is
  selected. They cannot be selected for another class.

## Subjects and teachers

`POST /subjects` adds the subject to every class in `classIds`, all or nothing, in one query.
`teacherId` and `department` are optional. The code is unique in the class.

```bash
curl -X POST "http://localhost:8081/api/v1/academics/school/14/subjects" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "classIds": [5, 6], "subjectName": "Mathematics", "subjectCode": "MAT-100",
        "department": "STEM", "teacherId": 21 }'
```

`201 Created`

```json
{ "message": "Subject created successfully." }
```

`PUT /subjects/{subjectId}` changes it for one class. Always send `teacherId`: without it the
subject has no teacher.

```json
{ "subjectName": "Mathematics", "subjectCode": "MAT-100", "department": "STEM",
  "teacherId": 22, "status": "ACTIVE" }
```

`PATCH /subjects/{subjectId}/teacher` sets only the teacher. If the subject has one already, the
new one takes over. To remove the teacher, use the `PUT` above without `teacherId`.

```bash
curl -X PATCH "http://localhost:8081/api/v1/academics/school/14/subjects/31/teacher" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "teacherId": 21 }'
```

```json
{ "message": "Teacher added to the subject successfully." }
```

`GET /subjects` has the subjects of all active classes. `teacher` is `null` when there is none yet.

```json
[
  { "id": 31, "classId": 5, "className": "Class 5", "sectionName": "A",
    "subjectName": "Mathematics", "subjectCode": "MAT-100", "department": "STEM", "status": "ACTIVE",
    "teacher": { "id": 21, "employeeCode": "T-1", "firstName": "Asha", "lastName": "Rao", "active": true } }
]
```

`GET /subjects/teachers/{teacherId}` gives the same fields for one teacher: every active subject
in the active classes of the current year. The list is empty if they teach nothing, and also works
for a teacher who was blocked, to see what somebody else must take over.

```bash
curl "http://localhost:8081/api/v1/academics/school/14/subjects/teachers/21" \
  -H "Authorization: Bearer $TOKEN"
```

`GET /subjects/mine` gives the same fields, only for the logged-in user, the current year and
active subjects.

`GET /subjects/teachers`

```json
[
  { "id": 21, "employeeCode": "T-1", "firstName": "Asha", "lastName": "Rao", "department": "STEM" }
]
```

- **Who can be a teacher:** every active user of the school, except those with the staff type
  `NON_TEACHING`. The role does not matter.
- **One teacher per subject and class.** If two people share one, add two subjects, such as
  Physics and Physics Lab.
- **A teacher leaves:** a blocked or deleted teacher stays on the subject with `"active": false`,
  so the school sees where a new one is needed. They cannot be given another subject.

## Errors

Every error has a `message`. Validation errors also list each field under `errors`.

| Code | When |
|---|---|
| 400 | A value is missing or invalid |
| 401 | Not logged in |
| 403 | The role does not have the module, or it is another school |
| 404 | The year, class, subject or teacher was not found, or no current year is set |
| 409 | The class and section or the subject code already exists, the year is archived, the class or subject is inactive, or a class would have rows with and without a section |
