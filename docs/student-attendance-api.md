# Student attendance API

The class teacher marks their own class and section, once a day.

| Action | Call |
|---|---|
| Am I a class teacher, and of which class? | `GET /api/v1/users/me` |
| Students of my class, with the attendance of one day | `GET /api/v1/attendance/classes/{classId}/students?date=` |
| Submit or correct one day | `PUT /api/v1/attendance/classes/{classId}` |

- **Who:** only the class teacher of that class (`school_classes.class_teacher_id`), in the
  current academic year. No role or module opens these APIs to anybody else, not even to the
  Super Admin or the IT admin. Everybody else gets 403. The answer is the same for a class of
  another school and for one that does not exist.
- **The school** must have purchased the `ATTENDANCE` module. No role needs it.
- `classId` is one class and section. There is no school ID to send: it comes from the login.

## Set up once

1. Back up the database and run `012_audit.sql` if it was not run yet, then:
   `mysql -u root -p evergreen_school < db/migrations/013_student_attendance.sql`
2. Start the new version of the backend.
3. Record the purchase, if the school does not have it (14 is the `id` of the school):

   ```sql
   INSERT INTO school_module_mapping (school_id, module_id, status)
   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'ATTENDANCE';
   ```
4. Select a class teacher: `PATCH /api/v1/academics/school/{schoolId}/classes/{classId}/class-teacher`.

## My profile

`GET /api/v1/users/me` has three new fields. Show the attendance menu when
`attendanceEnabled` and `classTeacher` are both true. One person can be the class teacher of
several classes, so it is a list.

```json
{
  "attendanceEnabled": true,
  "classTeacher": true,
  "classTeacherOf": [
    {
      "classId": 12,
      "className": "Class 10",
      "sectionName": "A",
      "academicYearId": 1,
      "yearName": "2026-2027"
    }
  ]
}
```

## Students of my class

```bash
curl "http://localhost:8081/api/v1/attendance/classes/12/students?date=2026-12-28" \
  -H "Authorization: Bearer $TOKEN"
```

Without `date` it is today. The class comes once, then the students by roll number.

```json
{
  "classDetails": {
    "classId": 12,
    "className": "Class 10",
    "sectionName": "A",
    "academicYearId": 1,
    "yearName": "2026-2027"
  },
  "date": "2026-12-28",
  "dayOff": null,
  "attendanceSubmitted": true,
  "students": [
    { "studentId": 101, "rollNumber": "1", "studentName": "Asha Suresh Patil", "status": "PRESENT" },
    { "studentId": 102, "rollNumber": "2", "studentName": "Rohan Jadhav", "status": "ABSENT" }
  ]
}
```

- `status` is null for a student who was not marked yet. Show them as present by default.
- `dayOff` has the name of the holiday, or `Weekly off`. Nobody can be marked then.

## Submit

Send every student of the list, in one of the two lists. Either all are saved or nobody.
Submitting the same day again corrects it.

```bash
curl -X PUT "http://localhost:8081/api/v1/attendance/classes/12" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "date": "2026-12-28", "presentStudentIds": [101, 103], "absentStudentIds": [102] }'
```

```json
{
  "message": "Attendance saved successfully.",
  "classId": 12,
  "date": "2026-12-28",
  "presentCount": 2,
  "absentCount": 1
}
```

| Status | When |
|---|---|
| 400 | A future date, a date outside the academic year, a student in both lists, or a student who was not in this class on this date |
| 401 | Not logged in |
| 403 | Not the class teacher of this class, or the school does not have the module |
| 409 | A weekly off or holiday, or a student is missing (somebody was added meanwhile: load the list again) |

Weekly offs and holidays are those of the HRMS settings. Without settings, Sunday is off.

## How it is stored

Only absent students get a row.

| class_attendance: class_id | attendance_date | student_ids |
|---|---|---|
| 12 | 2026-12-28 | [101, 102, 103] |

| student_absences: class_id | attendance_date | student_id |
|---|---|---|
| 12 | 2026-12-28 | 102 |

- **Absent:** the student has a row in `student_absences`.
- **Present:** the student is in `student_ids` of that day and has no such row.
- **Not marked:** the student is not in `student_ids` of any class that day, for example
  because they joined later, or because nobody submitted that day. Never count this as present.

A student who changes class keeps their earlier days in the old class. The old class teacher
can still correct those days, and the new one cannot mark them again.
