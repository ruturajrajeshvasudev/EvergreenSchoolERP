# Fee management API

Fee types, the fee structures of the classes, bulk assignment to students, and payments.

All paths start with `/api/v1/fees/school/{schoolId}`. `schoolId` is the `id`
(primary key) of the school.

| Action | Call |
|---|---|
| Fee types of the school | `GET /types` |
| Add a fee type | `POST /types` |
| Edit a fee type, or make it inactive | `PUT /types/{typeId}` |
| Fee structures of all classes of a year | `GET /structures?yearId=` |
| Create a fee structure for one or more classes | `POST /structures` |
| Edit a fee structure, or make it inactive | `PUT /structures/{structureId}` |
| Students who can get a structure | `GET /structures/{structureId}/students` |
| **Assign a structure to the selected students** | `POST /assignments` |
| Students with total, paid and due | `GET /students?onlyDue=true&page=0&size=20` |
| One student: all fees and payments | `GET /students/{studentId}` |
| Change or cancel one fee of a student | `PUT /student-fees/{studentFeeId}` |
| Record a payment | `POST /payments` |
| Receipts | `GET /payments?studentId=&fromDate=&toDate=&page=0` |

- **Who:** the IT admin, and every role with the `FEE_MGMT` module.
- **Which school:** another school's ID in the URL answers 403. A class, fee, structure or
  student of another school is refused.
- **Which year:** without `yearId`, the current one is used.
- Registering a student never charges anything. Only `POST /assignments` does.

## Set up once

1. Back up the database and run the script after 008, then start the new version:
   `mysql -u root -p evergreen_school < db/migrations/009_fee_management.sql`.
   Then run `010_classes_and_subjects.sql` and `011_class_teacher.sql`, also before the start.
2. The school needs the `FEE_MGMT` module, and a role that has it:

```sql
INSERT INTO school_module_mapping (school_id, module_id, status)
SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'FEE_MGMT';
```

The class dropdown comes from `GET /api/v1/academics/school/{schoolId}/options`,
which is open to roles with `FEE_MGMT`.

For the examples:

```bash
BASE=http://localhost:8081/api/v1/fees/school/14
TOKEN=<accessToken from the login>
```

## Fee types

`chargeFrequency`: `YEARLY` (once per year, also in a college with two semesters) or
`SEMESTER` (once in every semester, for example an exam fee). A school uses `YEARLY`.

```bash
curl -X POST "$BASE/types" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "feeName": "Tuition fee", "chargeFrequency": "YEARLY" }'
```

`201 Created`

```json
{ "message": "Fee created successfully." }
```

`GET /types`

```json
[{ "id": 1, "feeName": "Tuition fee", "chargeFrequency": "YEARLY", "status": "ACTIVE" }]
```

`PUT /types/1` takes the same fields and `status` (`ACTIVE` or `INACTIVE`).

## Fee structures

One structure is a named set of fees for one class and section. With several `classIds`, such as
Class 5 A, B and C, each gets its own copy. A later change is made in each copy. An optional fee such as transport is a second
structure of the class, assigned only to the students who take it.

```bash
curl -X POST "$BASE/structures" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{
    "classIds": [5, 6],
    "structureName": "Class 5 fees",
    "fees": [
      { "feeTypeId": 1, "amount": 32000, "dueDate": "2026-06-30" },
      { "feeTypeId": 2, "amount": 8000, "dueDate": "2026-06-30" },
      { "feeTypeId": 3, "amount": 5000, "dueDate": "2026-07-31" }
    ]
  }'
```

`201 Created`

```json
{ "message": "Fee structure created successfully." }
```

`GET /structures` has every active class. `structures` is empty if nothing was set yet.

```json
[
  { "classId": 5, "className": "Class 5", "sectionName": "A",
    "structures": [
      { "id": 20, "structureName": "Class 5 fees", "status": "ACTIVE", "totalAmount": 45000.00,
        "fees": [
          { "feeTypeId": 1, "feeName": "Tuition fee", "chargeFrequency": "YEARLY",
            "amount": 32000.00, "dueDate": "2026-06-30" }
        ] }
    ] }
]
```

`PUT /structures/20` takes `structureName`, `status` and the full list of `fees`: a fee that is
left out is taken out of the structure. Students who were already charged keep their amounts.
With `"updateUnpaid": true`, those who paid nothing and have no amount of their own get the new
amounts and due dates. A student who moved to another section after the charge keeps the
structure of the old section.

## Assign fees to students

1. `GET /structures/20/students` lists the active students of the class, for the checkboxes and
   Select All. It is not paged, so Select All really means all.

```json
[
  { "studentId": 101, "admissionNumber": "ADM-2026-001", "firstName": "Asha", "middleName": null,
    "lastName": "Patil", "sectionName": "A", "rollNumber": "12", "assignmentStatus": "NOT_ASSIGNED" }
]
```

`assignmentStatus`: `NOT_ASSIGNED`, `PARTLY_ASSIGNED` (some fees are missing, for example one
that was added to the structure later) or `ASSIGNED`.

2. The admin selects, reviews and submits:

```bash
curl -X POST "$BASE/assignments" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{ "studentIds": [101, 102, 103], "academicYearId": 1, "feeStructureId": 20 }'
```

`200 OK`

```json
{
  "totalSelected": 3,
  "successfullyAssigned": 2,
  "alreadyAssigned": 1,
  "message": "Fees assigned successfully."
}
```

- `totalSelected` counts different students. An ID that is sent twice counts once.
- `successfullyAssigned`: students who got at least one fee now. A partly assigned student gets
  only what is missing.
- Sending the same request again charges nobody. The unique key on student, fee type and period
  also makes a double charge impossible in the database.
- All or nothing: if one student is not an active student of this class and year, nothing is
  saved, and the message names the student IDs.
- At most 2000 students in one request. It uses 5 queries, for one student or for 2000.

## Dues

`GET /students` filters: `yearId`, `classId`, `status` (of the student), `search`
(name or admission number) and `onlyDue`. In a college the totals are of both semesters.

```json
{
  "content": [
    { "studentId": 101, "admissionNumber": "ADM-2026-001", "firstName": "Asha", "middleName": null,
      "lastName": "Patil", "status": "ACTIVE", "classId": 5, "className": "Class 5", "sectionName": "A",
      "totalAmount": 45000.00, "paidAmount": 28000.00, "dueAmount": 17000.00, "previousDues": 0.00 }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`GET /students/101`. Here `totalAmount`, `paidAmount` and `dueAmount` are of all years, and
`previousDues` is the part of `dueAmount` from earlier years.

```json
{
  "studentId": 101, "admissionNumber": "ADM-2026-001",
  "firstName": "Asha", "middleName": null, "lastName": "Patil",
  "totalAmount": 45000.00, "paidAmount": 20000.00, "dueAmount": 25000.00, "previousDues": 0.00,
  "fees": [
    { "id": 9001, "academicYearId": 1, "yearName": "2026-2027", "chargePeriod": "2026-27",
      "feeStructureId": 20, "feeTypeId": 1, "feeName": "Tuition fee",
      "structureAmount": 32000.00, "amount": 32000.00, "paidAmount": 20000.00, "dueAmount": 12000.00,
      "dueDate": "2026-06-30", "note": null, "status": "ACTIVE" }
  ],
  "payments": [
    { "id": 1, "receiptNumber": 1, "studentFeeId": 9001, "feeName": "Tuition fee",
      "chargePeriod": "2026-27", "academicYearId": 1, "yearName": "2026-2027", "amount": 20000.00,
      "paymentDate": "2026-06-20", "paymentMode": "UPI", "referenceNumber": "417205993821" }
  ]
}
```

`PUT /student-fees/9001` changes one fee of one student: a concession, a student who joined
mid-year or changed class, or a fee they do not have to pay (`"status": "CANCELLED"`). A `note`
is required when the amount differs from the structure or the fee is cancelled.

```json
{ "amount": 30000, "dueDate": "2026-06-30", "status": "ACTIVE", "note": "Sibling concession" }
```

## Payments

One payment can cover several fees of a student. `paymentMode`: `CASH`, `UPI`, `BANK_TRANSFER`,
`CARD`, `CHEQUE`. `referenceNumber` is optional.

```bash
curl -X POST "$BASE/payments" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{
    "studentId": 101, "paymentDate": "2026-06-20", "paymentMode": "UPI",
    "referenceNumber": "417205993821",
    "items": [ { "studentFeeId": 9001, "amount": 20000 }, { "studentFeeId": 9002, "amount": 8000 } ]
  }'
```

`201 Created`

```json
{ "receiptNumber": 1, "amount": 28000, "message": "Payment recorded successfully." }
```

- Every school counts its receipts 1, 2, 3.
- The payment is saved with the academic year that is current when it is recorded.
- Old dues can be paid after the year is archived.
- A payment above the balance of a fee is refused. Two equal part payments are both saved, so
  the UI must disable the Save button while a request is running.
- Payments cannot be changed or deleted. There is no refund yet.

`GET /payments` has one line per receipt, the newest first:

```json
{
  "content": [
    { "receiptNumber": 1, "studentId": 101, "admissionNumber": "ADM-2026-001",
      "firstName": "Asha", "middleName": null, "lastName": "Patil", "amount": 28000.00,
      "feeNames": "Maintenance fee, Tuition fee", "paymentDate": "2026-06-20",
      "paymentMode": "UPI", "referenceNumber": "417205993821" }
  ],
  "number": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

## Next academic year

`CALL prepare_academic_year(...)` works as before and now also copies the active fee structures.
Due dates move by as many months as there are between the two start dates. Nobody is charged by
it: change the amounts first, then assign.

## Errors

Every error has a `message`. Validation errors also list each field under `errors`.

| Code | When |
|---|---|
| 400 | A value is missing or invalid, the same fee is sent twice, the structure is of another year, a selected student is not an active student of the class, or a note is missing |
| 401 | Not logged in |
| 403 | The role does not have the module, or it is another school |
| 404 | The fee, class, structure, student or year was not found |
| 409 | The name exists already, the year is archived, the structure or class is inactive, the fee is in use, the payment is more than the balance, or the amount is less than what was paid |
