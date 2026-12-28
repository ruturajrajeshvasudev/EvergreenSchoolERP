# Promotion API

Moves a whole class to the next academic year, or to the next semester in a college. The class
teacher sends a request for their own class. The students only move when the Super Admin approves.

All calls start with `/api/v1/promotions/school/{schoolId}`.

| Action | Call | Who |
|---|---|---|
| One class with students and results | `GET /classes/{classId}` | Class teacher, Super Admin |
| Send or correct the request | `PUT /classes/{classId}/request` | Class teacher |
| Every class with its status | `GET /requests` | Super Admin |
| Approve, and move the students | `POST /classes/{classId}/approve` | Super Admin |
| Send it back with a reason | `POST /classes/{classId}/return` | Super Admin |

- The school must have purchased `STUDENT_MGMT`. No role needs the module for these calls.
- `classId` is the class and section of the **old** year.
- The class teacher can use only their own class, in the current year. For every other class the
  answer is 403, also if it does not exist.
- The IT admin may do everything the Super Admin may.

## Set up once

Back up the database, and run this after 016 and before starting the new version:

`mysql -u root -p evergreen_school < db/migrations/017_class_promotion.sql`

There is no new table and no new module. The script adds columns to `school_classes` and
`student_academic_mapping`.

## Every year

1. Prepare the next year. It copies the classes, so the new classes exist:

   `CALL prepare_academic_year(16, '2027-2028', '2027-28', '2027-04-01', '2028-03-31', NULL);`
2. The class teachers send their classes, and the Super Admin approves them.
3. Switch the year: `CALL switch_academic_year(16, '2027-2028');`

A class that was forgotten can still be approved by the Super Admin after step 3. Open the list
with `?yearId=` of the old year.

Approve after the last school day. Students who left or passed out are no longer active after the
approval, so they are missing in new attendance lists and in exams that are not locked.

## The decisions

| `decision` | Who may select it | After the approval |
|---|---|---|
| `PROMOTE` | Class teacher, Super Admin | A row in the new class |
| `REPEAT` | Super Admin | A row in the same class of the new year |
| `LEFT` | Class teacher, Super Admin | The student becomes `TRANSFERRED` |
| `PASSED_OUT` | Class teacher, Super Admin | The student becomes `PASSED_OUT` |
| `null` | | The Super Admin must decide |

A student who failed in the latest exam with locked marks always has `null`. The class teacher can
only change that to `LEFT`. The class cannot be approved while anybody has `null`.

## 1. One class

`GET /api/v1/promotions/school/16/classes/12`

```json
{
  "classDetails": { "classId": 12, "className": "Class 9", "sectionName": "A", "academicYearId": 4, "yearName": "2026-2027" },
  "classTeacher": { "id": 41, "employeeCode": "EMP-8", "firstName": "Amit", "lastName": "Rao", "active": true },
  "nextYear": { "academicYearId": 9, "yearName": "2027-2028" },
  "status": "REQUESTED",
  "requestedAt": "2027-03-28T11:20:05.123456",
  "requestedBy": "Amit Rao",
  "decidedAt": null,
  "decidedBy": null,
  "note": null,
  "exam": { "examId": 36, "examName": "Final exam", "endDate": "2027-03-20" },
  "openExams": 0,
  "canRequest": false,
  "canApprove": true,
  "nextClasses": [
    { "classId": 45, "className": "Class 10", "sectionName": "A", "capacity": 50, "students": 0 }
  ],
  "students": [
    {
      "studentId": 2130,
      "admissionNumber": "ADM-130",
      "rollNumber": "1",
      "studentName": "Asha Patil",
      "examResult": "PASS",
      "percentage": 81.5,
      "decision": "PROMOTE",
      "nextClassId": 45,
      "newClassId": null
    },
    {
      "studentId": 2131,
      "admissionNumber": "ADM-131",
      "rollNumber": "2",
      "studentName": "Ravi Shinde",
      "examResult": "FAIL",
      "percentage": 28,
      "decision": null,
      "nextClassId": null,
      "newClassId": null
    }
  ]
}
```

- `status` is null (nothing sent), `REQUESTED`, `RETURNED` or `APPROVED`. `note` is the reason
  when it was returned.
- As long as nothing is sent, everybody has `PROMOTE`, except who failed.
- `newClassId` is the class in the new year. If it is there before the approval, somebody placed
  the student by hand. The student keeps that class and cannot be selected.
- `nextYear` is null when the next year is not prepared yet.
- `exam` and the results are null when no exam of the class is locked.
- Show a warning when `openExams` is more than 0, or when a new class would get more students than
  its `capacity`. The backend does not refuse either.
- Use `canRequest` and `canApprove` to show or hide the buttons. The backend checks them again.

## 2. Send the request

`PUT /api/v1/promotions/school/16/classes/12/request`

```json
{
  "nextClassId": 45,
  "exceptions": [
    { "studentId": 2140, "decision": "LEFT" },
    { "studentId": 2141, "decision": null },
    { "studentId": 2142, "decision": "PROMOTE", "nextClassId": 46 }
  ]
}
```

For the last class, for example Class 12: `{ "lastClass": true }`. Then everybody who is not an
exception has passed out.

Answer:

```json
{
  "message": "Promotion request sent to the Super Admin.",
  "promoted": 46,
  "repeated": 0,
  "left": 1,
  "passedOut": 0,
  "withoutDecision": 3,
  "alreadyInNewYear": 0
}
```

- Send either `nextClassId` or `lastClass`, and only the exceptions.
- Sending again replaces the request, until it is approved.
- The same class name in the new year is refused (400), because that would be repeating.

## 3. Every class

`GET /api/v1/promotions/school/16/requests` (another year: `?yearId=4`)

```json
[
  {
    "classId": 12,
    "className": "Class 9",
    "sectionName": "A",
    "classTeacher": { "id": 41, "employeeCode": "EMP-8", "firstName": "Amit", "lastName": "Rao", "active": true },
    "status": "REQUESTED",
    "requestedAt": "2027-03-28T11:20:05.123456",
    "decidedAt": null,
    "students": 50,
    "alreadyInNewYear": 0
  }
]
```

## 4. Approve

`POST /api/v1/promotions/school/16/classes/12/approve`

With a request, send its `requestedAt` exactly as you got it, and only the students whose decision
is new or different:

```json
{
  "requestedAt": "2027-03-28T11:20:05.123456",
  "decisions": [
    { "studentId": 2131, "decision": "REPEAT" },
    { "studentId": 2141, "decision": "PROMOTE", "nextClassId": 45 }
  ]
}
```

- `PROMOTE` needs a `nextClassId` here. `REPEAT` without one takes the same class and section of
  the new year. If the new year has no such class, for example in a college, send it.
- If the class teacher changed the request in the meantime, the answer is 409 and nothing is saved.
  Load the class again.

Without a request, for example when the class has no class teacher, leave `requestedAt` out and send
`nextClassId` or `lastClass`, as in step 2:

```json
{ "nextClassId": 45, "decisions": [ { "studentId": 2131, "decision": "REPEAT" } ] }
```

The answer has the same numbers as in step 2. Either the whole class is saved or nothing.

## 5. Send it back

`POST /api/v1/promotions/school/16/classes/12/return`

```json
{ "reason": "Please check the sections of Class 10." }
```

Answer: `{ "message": "The request was sent back." }`

## After the approval

- The old class, roll numbers, marks, attendance and fees stay in the old year. Unpaid fees are
  previous dues in the new year.
- The roll number in the new class is empty. Enter it with `PUT /api/v1/students/school/{schoolId}/{studentId}`.
- New fees are not charged by themselves. Assign them with the fee assignment.
- There is no undo for a class. Correct one student with the student update, and the status with
  `PATCH /api/v1/students/school/{schoolId}/{studentId}/status`.

## Errors

| Status | When |
|---|---|
| 400 | A wrong class, student or decision. The message names it |
| 403 | Not the class teacher or Super Admin, another school, or the module is not purchased |
| 404 | The Super Admin sent a class or year that does not exist |
| 409 | Already promoted, next year not prepared, students without a decision, or the request changed |

## Test

`python3 e2e/new_modules_flow.py` checks the promotion together with the other new modules.
`e2e/audit_flow.py` checks every case, only on a separate test database.
