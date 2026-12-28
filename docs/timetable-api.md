# Timetable API

The Super Admin sets the school day once: when the school starts and ends, the periods and the
breaks. It is the same for all classes and all days. The class teacher then fills the week of
their own class. The Super Admin can fill the week of every class.

| Action | Call | Who may do it |
|---|---|---|
| Get the school timings | `GET /api/v1/timetable/school/{schoolId}/timings` | Everybody of the school |
| Create the school timings | `POST /api/v1/timetable/school/{schoolId}/timings` | Super Admin |
| Update the school timings | `PUT /api/v1/timetable/school/{schoolId}/timings` | Super Admin |
| Timetable of a class | `GET /api/v1/timetable/school/{schoolId}/classes/{classId}` | Everybody of the school |
| Timetable of a teacher | `GET /api/v1/timetable/school/{schoolId}/teachers/{teacherId}` | Everybody of the school |
| Add lessons | `POST /api/v1/timetable/school/{schoolId}/classes/{classId}/slots` | Class teacher of this class, Super Admin |
| Change a lesson | `PUT /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | Class teacher of this class, Super Admin |
| Remove a lesson | `DELETE /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | Class teacher of this class, Super Admin |

- The school must have purchased `TIMETABLE_MGMT`. No role needs the module. Then
  `timetableEnabled` is true in `GET /api/v1/users/me`.
- The IT admin may do everything the Super Admin may.
- `schoolId` is the `id` of the school. A school user who sends another one gets 403.
- A teacher sees their own week with their own user ID.

## Set up once

Back up the database, run the earlier scripts first if they are missing, and then this one
before starting the new version:

`mysql -u root -p evergreen_school < db/migrations/015_timetable.sql`

Then record the purchase, for example for school 16:

```sql
INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT 16, id, 'ACTIVE' FROM modules WHERE module_key = 'TIMETABLE_MGMT';
```

## Create the school timings

`POST /api/v1/timetable/school/16/timings`

```json
{
  "startTime": "08:00",
  "endTime": "14:00",
  "periods": [
    { "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45" },
    { "type": "PERIOD", "name": "Period 2", "startTime": "08:45", "endTime": "09:30" },
    { "type": "BREAK", "name": "Short break 1", "startTime": "09:30", "endTime": "09:45" },
    { "type": "PERIOD", "name": "Period 3", "startTime": "09:45", "endTime": "10:30" },
    { "type": "PERIOD", "name": "Period 4", "startTime": "10:30", "endTime": "11:15" },
    { "type": "BREAK", "name": "Lunch break", "startTime": "11:15", "endTime": "12:00" },
    { "type": "PERIOD", "name": "Period 5", "startTime": "12:00", "endTime": "12:45" },
    { "type": "BREAK", "name": "Short break 2", "startTime": "12:45", "endTime": "13:00" },
    { "type": "PERIOD", "name": "Period 6", "startTime": "13:00", "endTime": "14:00" }
  ]
}
```

Answer, 201: `{ "message": "School timings saved successfully." }`

- Times are `HH:mm`, 24 hours. `type` is `PERIOD` or `BREAK`.
- Periods and breaks must be inside the school time and must not overlap. Every name is used
  once. Time between two of them may stay free. At most 30 in a day.

## Get the school timings

`GET /api/v1/timetable/school/16/timings`

```json
{
  "academicYearId": 4,
  "yearName": "2026-2027",
  "startTime": "08:00",
  "endTime": "14:00",
  "numberOfPeriods": 6,
  "periods": [
    { "id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45" },
    { "id": 3, "type": "BREAK", "name": "Short break 1", "startTime": "09:30", "endTime": "09:45" }
  ]
}
```

The list is shortened here. 404 means that the timings are not set yet: show the create form.
Without `?yearId=` it is the current year. `POST` and `PUT` take `yearId` too, to prepare the
next year. When the next year is created, it starts with a copy of the timings, without lessons.

## Update the school timings

`PUT /api/v1/timetable/school/16/timings` with the same body as for create. Send the whole day,
and **send the `id` of every period from GET**. Without an `id` it is a new period.

- Another name or time: the lessons stay in the period.
- A period that is left out, or becomes a `BREAK`: if classes have lessons in it, the answer is
  409 and nothing changes. Show the message, and after the user confirms, send the same request
  with `?removeLessons=true`. These lessons are then removed for good.

```json
{ "status": 409, "message": "The timetables of the classes have 12 lessons in Period 6. Please confirm that they are removed." }
```

## Add lessons

`POST /api/v1/timetable/school/16/classes/12/slots`. One lesson, or the whole week in one call.
All are saved, or none.

```json
{
  "slots": [
    { "subjectId": 21, "day": "MONDAY", "periodId": 1 },
    { "subjectId": 22, "day": "MONDAY", "periodId": 2, "room": "Physics lab" }
  ]
}
```

Answer, 201: `{ "message": "Timetable saved successfully." }`

- `subjectId` must be a subject of this class. It also says who teaches the lesson, so no
  teacher is sent. A subject without a teacher answers 409.
- `day` is `MONDAY` to `SUNDAY`. `periodId` must be a `PERIOD`, not a break.
- `room` is only for a lesson in another room. Without it, it is the room of the class
  (`room` in the classes API), and it follows when the class moves to another room.

**Clashes.** A class has one lesson at a time, a teacher teaches one class at a time, and a room
is used by one class at a time. Otherwise the answer is 409:

```json
{ "status": 409, "message": "The timetable has a clash. Monday, Period 1: Sneha Kulkarni already teaches Class 10 B." }
```

Rooms are compared as text: "Lab" and "lab" are the same, "Room 101" and "101" are not. A class
without a room never has a room clash.

## Change or remove a lesson

`PUT /api/v1/timetable/school/16/classes/12/slots/31` with one lesson. Send all fields.

```json
{ "subjectId": 21, "day": "TUESDAY", "periodId": 4, "room": null }
```

Answer, 200: `{ "message": "Timetable updated successfully." }`

`DELETE` on the same address answers 204 without a body.

## Timetable of a class

`GET /api/v1/timetable/school/16/classes/12`

```json
{
  "classId": 12,
  "className": "Class 10",
  "sectionName": "A",
  "room": "Room 101",
  "academicYearId": 4,
  "yearName": "2026-2027",
  "classTeacher": { "id": 31, "employeeCode": "EMP-003", "firstName": "Sneha", "lastName": "Kulkarni", "active": true },
  "canEdit": true,
  "periods": [
    { "id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45" }
  ],
  "subjects": [
    { "id": 21, "subjectName": "Mathematics", "subjectCode": "MAT",
      "teacher": { "id": 31, "employeeCode": "EMP-003", "firstName": "Sneha", "lastName": "Kulkarni", "active": true } }
  ],
  "slots": [
    { "id": 31, "day": "MONDAY", "periodId": 1, "subjectId": 21, "subjectName": "Mathematics",
      "teacher": { "id": 31, "employeeCode": "EMP-003", "firstName": "Sneha", "lastName": "Kulkarni", "active": true },
      "room": "Room 101" }
  ]
}
```

- `periods` are the rows of the grid, with the breaks. A period without a slot is free.
- `subjects` fills the form for a new lesson.
- Show the add, change and remove buttons only when `canEdit` is true.
- `periods` is empty until the Super Admin has set the school timings.

## Timetable of a teacher

`GET /api/v1/timetable/school/16/teachers/31`, for another year with `?yearId=`.

```json
{
  "teacher": { "id": 31, "employeeCode": "EMP-003", "firstName": "Sneha", "lastName": "Kulkarni", "active": true },
  "academicYearId": 4,
  "yearName": "2026-2027",
  "periods": [
    { "id": 1, "type": "PERIOD", "name": "Period 1", "startTime": "08:00", "endTime": "08:45" }
  ],
  "slots": [
    { "id": 31, "day": "MONDAY", "periodId": 1, "subjectId": 21, "subjectName": "Mathematics",
      "classId": 12, "className": "Class 10", "sectionName": "A", "room": "Room 101" }
  ]
}
```

## What changes in Academic Management

- Another teacher for a subject also takes over its lessons. If the new teacher is busy in one
  of those periods, the answer is 409 and nothing changes.
- The same when a class gets another room that is in use at that time, or becomes active again.
- An inactive subject leaves the timetable. A subject without a teacher keeps its lessons.

## Errors

| Status | When |
|---|---|
| 400 | A missing or wrong value, overlapping periods, a lesson in a break, a subject or period that does not belong to this class or year |
| 401 | Not logged in |
| 403 | Another school, the module is not purchased, not the Super Admin for the timings, not the class teacher for a lesson |
| 404 | The class, teacher, lesson or year is not in this school, or the timings are not set |
| 409 | A clash, timings that are already set, lessons in a removed period, a subject without a teacher, no school timings yet, an archived year |
