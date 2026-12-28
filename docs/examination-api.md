# Examination API

Exams, marks and report cards. The Super Admin creates an exam and opens it. The class teacher
then sets what each subject is out of. Subject teachers enter the marks of their own subject, and
the class teacher can enter any subject of their class. When every mark is there, the class
teacher locks the class, and the report cards are ready.

The backend makes no PDF. It returns all data of the report cards, and the UI prints them.

All calls start with `/api/v1/exams/school/{schoolId}`.

**Super Admin**

| Action | Call |
|---|---|
| Set the grades | `PUT /grades` |
| Create an exam, not visible to teachers yet | `POST` (no further path) |
| Change an exam or its classes | `PUT /{examId}` |
| Open it for the teachers | `POST /{examId}/open` |
| Follow the progress of every class | `GET /{examId}` |
| Open a locked class again | `POST /{examId}/classes/{classId}/reopen` |
| Delete an exam without marks | `DELETE /{examId}` |

**Class teacher, only for their own class** (the Super Admin for every class)

| Action | Call |
|---|---|
| Set what every subject is out of | `PUT /{examId}/classes/{classId}/subjects` |
| Lock all marks | `POST /{examId}/classes/{classId}/lock` |
| Report cards of the class | `GET /{examId}/classes/{classId}/results` |
| Report card of one student | `GET /{examId}/students/{studentId}/report-card` |

**Subject teacher, only for their own subjects** (the class teacher and Super Admin for all)

| Action | Call |
|---|---|
| The class with its subjects | `GET /{examId}/classes/{classId}` |
| The students with their marks | `GET /{examId}/classes/{classId}/subjects/{subjectId}/marks` |
| Save marks | `PUT /{examId}/classes/{classId}/subjects/{subjectId}/marks` |

**Everybody of the school**

| Action | Call |
|---|---|
| The exams | `GET` (no further path) |
| The grades | `GET /grades` |

- The school must have purchased `EXAMINATION`. No role needs the module. Then
  `examinationEnabled` is true in `GET /api/v1/users/me`.
- The IT admin may do everything the Super Admin may.
- `schoolId` is the `id` of the school. A school user who sends another one gets 403.

## Set up once

Back up the database, run the earlier scripts first if they are missing, and then this one
before starting the new version:

`mysql -u root -p evergreen_school < db/migrations/016_examination.sql`

Then record the purchase, for example for school 16:

```sql
INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT 16, id, 'ACTIVE' FROM modules WHERE module_key = 'EXAMINATION';
```

## 1. Set the grades

`PUT /api/v1/exams/school/16/grades`

```json
{
  "grades": [
    { "grade": "A1", "minPercentage": 91 },
    { "grade": "A2", "minPercentage": 81 },
    { "grade": "B1", "minPercentage": 71 },
    { "grade": "B2", "minPercentage": 61 },
    { "grade": "C1", "minPercentage": 51 },
    { "grade": "C2", "minPercentage": 41 },
    { "grade": "D", "minPercentage": 33 },
    { "grade": "E", "minPercentage": 0 }
  ]
}
```

Answer: `{ "message": "Grades saved successfully." }`

- This replaces all grades of the year. The lowest grade must start at 0. At most 20 grades.
- Without `?yearId=` it is the current year. The next year starts with a copy.
- When classes are already locked, a change also changes the grades on their report cards. The
  answer is then 409. Ask the user, and send it again with `?changeLockedResults=true`.
- Without any grades the report cards still work, and `grade` is null.

`GET /grades` returns `academicYearId`, `yearName` and the same `grades` list.

## 2. Create an exam

`POST /api/v1/exams/school/16`

```json
{
  "examName": "Mid-term exam",
  "description": "First half",
  "startDate": "2026-10-05",
  "endDate": "2026-10-20",
  "classIds": [12, 13]
}
```

Answer, 201: `{ "id": 36, "message": "Exam created successfully." }`

- `description` may be left out. Without `classIds` every active class of the year is added.
- `academicYearId` is only needed for another year than the current one.
- The start date must be in the academic year, and the end date at most 180 days later.
- The status is `DRAFT`, and no teacher can see it. `POST /36/open` makes it `OPEN`.

`PUT /36` takes the same body without `academicYearId`, also when the exam is open. `classIds` is
the whole list; without it the classes stay as they are. A class with marks cannot be taken out,
and an exam with marks cannot be deleted (409).

## 3. The exams

`GET /api/v1/exams/school/16`, or with `?yearId=` for another year

```json
[
  {
    "id": 36,
    "examName": "Mid-term exam",
    "description": "First half",
    "startDate": "2026-10-05",
    "endDate": "2026-10-20",
    "status": "OPEN",
    "totalClasses": 2,
    "lockedClasses": 0,
    "myClasses": [
      { "classId": 12, "className": "Class 10", "sectionName": "A", "status": "OPEN", "classTeacher": true }
    ]
  }
]
```

A teacher gets only open exams, and `myClasses` are the classes in which they enter marks.
`classTeacher` is false where they only teach a subject. The Super Admin gets all exams.

## 4. The class with its subjects

`GET /api/v1/exams/school/16/36/classes/12`

```json
{
  "examId": 36,
  "examName": "Mid-term exam",
  "startDate": "2026-10-05",
  "endDate": "2026-10-20",
  "examStatus": "OPEN",
  "classDetails": { "classId": 12, "className": "Class 10", "sectionName": "A", "academicYearId": 4, "yearName": "2026-2027" },
  "classTeacher": { "id": 40, "employeeCode": "EMP-7", "firstName": "Neha", "lastName": "Shah", "active": true },
  "status": "OPEN",
  "lockedAt": null,
  "reopenedAt": null,
  "canSetSubjects": true,
  "canLock": true,
  "subjects": [
    {
      "subjectId": 318,
      "subjectName": "Science",
      "subjectCode": "SCI",
      "teacher": { "id": 41, "employeeCode": "EMP-8", "firstName": "Amit", "lastName": "Rao", "active": true },
      "inExam": true,
      "theoryMaxMarks": 50,
      "theoryPassingMarks": 18,
      "practicalMaxMarks": 20,
      "practicalPassingMarks": 7,
      "students": 50,
      "entered": 50,
      "canEnterMarks": true
    }
  ]
}
```

- The class teacher gets every subject, a subject teacher only their own.
- Use `canSetSubjects`, `canLock` and `canEnterMarks` to show or hide the buttons. The backend
  checks the same rules again.
- `inExam` is false as long as the class teacher has not set what the subject is out of.
- `entered` of `students` have complete marks.

## 5. Set what every subject is out of

`PUT /api/v1/exams/school/16/36/classes/12/subjects`

```json
{
  "subjects": [
    { "subjectId": 317, "theoryMaxMarks": 50, "theoryPassingMarks": 18 },
    { "subjectId": 318, "theoryMaxMarks": 50, "theoryPassingMarks": 18, "practicalMaxMarks": 20, "practicalPassingMarks": 7 }
  ]
}
```

Answer: `{ "message": "Subjects saved successfully." }`

- Send all subjects of the exam. A subject that is left out has no exam.
- Theory, practical or both. A subject with both must be passed in both.
- If a subject or part with marks would be removed, the answer is 409. Ask the user, and send it
  again with `?removeMarks=true`. The marks are then deleted.
- The maximum cannot be less than marks that are already saved (409).

## 6. The students with their marks

`GET /api/v1/exams/school/16/36/classes/12/subjects/318/marks`

```json
{
  "examId": 36,
  "examName": "Mid-term exam",
  "classDetails": { "classId": 12, "className": "Class 10", "sectionName": "A", "academicYearId": 4, "yearName": "2026-2027" },
  "status": "OPEN",
  "canEnterMarks": true,
  "subject": {
    "subjectId": 318,
    "subjectName": "Science",
    "subjectCode": "SCI",
    "teacher": { "id": 41, "employeeCode": "EMP-8", "firstName": "Amit", "lastName": "Rao", "active": true },
    "theoryMaxMarks": 50,
    "theoryPassingMarks": 18,
    "practicalMaxMarks": 20,
    "practicalPassingMarks": 7
  },
  "students": [
    {
      "studentId": 2130,
      "rollNumber": "1",
      "studentName": "Asha Patil",
      "theory": null,
      "theoryAbsent": true,
      "practical": 15,
      "practicalAbsent": false,
      "notApplicable": false,
      "complete": true,
      "savedBy": "Amit Rao",
      "savedAt": "2026-10-22T18:42:27.713958"
    }
  ]
}
```

The students come in the order of their roll numbers. 409 means that the class teacher has not
set yet what the subject is out of.

## 7. Save marks

`PUT /api/v1/exams/school/16/36/classes/12/subjects/318/marks`

```json
{
  "marks": [
    { "studentId": 2130, "theoryAbsent": true, "practical": 15 },
    { "studentId": 2131, "theory": 40.5, "practical": 18 },
    { "studentId": 2132, "notApplicable": true }
  ]
}
```

Answer: `{ "message": "Marks saved successfully.", "students": 50, "entered": 3 }`

- Send the whole class or only some students. Students who are left out stay as they are.
- What is sent for a student replaces everything saved for them. Only the `studentId` removes
  their marks again.
- `notApplicable` is for a student who does not take the subject. It does not count in the total.
- Marks can have two decimals. If one value is wrong, nothing is saved, and the message names the
  students.

## 8. Lock

`POST /api/v1/exams/school/16/36/classes/12/lock`, without a body

Answer: `{ "message": "Marks locked successfully. The report cards are ready." }`

- Every student needs marks, absent or not applicable in every subject. Otherwise the answer is
  409, for example `Marks are still missing: Maths (6 students).`
- After that nobody can change the marks. Only the Super Admin can open the class again with
  `POST /{examId}/classes/{classId}/reopen`. The report cards are then hidden until the next lock.

## 9. Report cards

`GET /api/v1/exams/school/16/36/students/2131/report-card`

```json
{
  "header": {
    "school": {
      "schoolName": "Green Valley School",
      "board": "CBSE",
      "addressLine1": "1 Test Road",
      "addressLine2": null,
      "city": "Pune",
      "state": "Maharashtra",
      "pincode": "411001",
      "contactNumber": "9876543210"
    },
    "examId": 36,
    "examName": "Mid-term exam",
    "startDate": "2026-10-05",
    "endDate": "2026-10-20",
    "classDetails": { "classId": 12, "className": "Class 10", "sectionName": "A", "academicYearId": 4, "yearName": "2026-2027" },
    "classTeacher": { "id": 40, "employeeCode": "EMP-7", "firstName": "Neha", "lastName": "Shah", "active": true },
    "lockedAt": "2026-10-25T18:42:27.733938",
    "grades": [
      { "grade": "A1", "minPercentage": 91 },
      { "grade": "A2", "minPercentage": 81 }
    ]
  },
  "student": {
    "studentId": 2131,
    "admissionNumber": "ADM-2",
    "rollNumber": "2",
    "studentName": "Asha Patil",
    "gender": "FEMALE",
    "dateOfBirth": "2015-06-12",
    "guardianName": "Suresh Patil",
    "subjects": [
      {
        "subjectId": 318,
        "subjectName": "Science",
        "subjectCode": "SCI",
        "theory": { "marks": 40.5, "absent": false, "maxMarks": 50, "passingMarks": 18 },
        "practical": { "marks": 18, "absent": false, "maxMarks": 20, "passingMarks": 7 },
        "marks": 58.5,
        "maxMarks": 70,
        "percentage": 83.57,
        "grade": "A2",
        "result": "PASS"
      }
    ],
    "totalMarks": 58.5,
    "totalMaxMarks": 70,
    "percentage": 83.57,
    "grade": "A2",
    "result": "PASS"
  }
}
```

`GET /{examId}/classes/{classId}/results` returns the whole class in one call, to print all report
cards together: the same `header` once, then `totalStudents`, `passed`, `failed` and `students`, a
list in which every entry is like `student` above.

- `result` is `PASS`, `FAIL` or `NOT_APPLICABLE`. A student passes when they pass every subject.
- `practical` is null when the subject has none, and `theory` too.
- Absent counts as 0 marks and is never a pass. Print AB when `absent` is true.
- The percentage is rounded to two decimals, and the grade follows from the rounded value.
- Before the lock the answer is 409.
- A student who changes class or leaves after the lock keeps the result in the old class.

## Progress for the Super Admin

`GET /api/v1/exams/school/16/36` returns the exam with `academicYearId`, `yearName` and every
class:

```json
{
  "classId": 12,
  "className": "Class 10",
  "sectionName": "A",
  "classTeacher": { "id": 40, "employeeCode": "EMP-7", "firstName": "Neha", "lastName": "Shah", "active": true },
  "status": "OPEN",
  "lockedAt": null,
  "students": 50,
  "subjects": 5,
  "marksEntered": 180,
  "marksExpected": 250
}
```

## Errors

| Status | When |
|---|---|
| 400 | A missing or wrong value, marks above the maximum, a student or subject that is not in this class |
| 401 | Not logged in |
| 403 | Another school, the module is not purchased, not the Super Admin for an exam, not the teacher of this class or subject, an exam that is not open yet |
| 404 | The exam, class, subject, student or year is not in this school |
| 409 | An exam name used twice in a year, a locked class, missing marks at the lock, report cards before the lock, a step that needs a confirmation, an archived year |
