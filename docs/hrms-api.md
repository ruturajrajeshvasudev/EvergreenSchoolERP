# HRMS API: staff leave and attendance

Every call starts with `/api/v1/hrms` and needs `Authorization: Bearer <accessToken>`.
`schoolId` is the `id` (primary key) of the school. All dates are dates in India.

## Set up once

1. Back up the database. Run 004 and 005 first, then
   `mysql -u root -p evergreen_school < db/migrations/006_hrms.sql`, before starting the
   new version.
2. Record the purchase (14 is the school):

   ```sql
   INSERT INTO school_module_mapping (school_id, module_id, status)
   SELECT 14, id, 'ACTIVE' FROM modules WHERE module_key = 'HRMS';
   ```

3. Select the module for the HR role with `PUT /api/v1/school-roles/{roleId}/modules`.
   Everybody with the module is HR here, whatever the name of the role.
4. HR adds the leave types and holidays.

## Who may do what

| Action | Call | Who |
|---|---|---|
| My balance | `GET /me/leave-balance` | Every employee, also without a role |
| My leaves | `GET /me/leaves?page=0&size=20` | Every employee |
| Apply | `POST /me/leaves` | Every employee |
| My attendance | `GET /me/attendance?month=2026-12` | Every employee |
| Holidays | `GET /school/{schoolId}/holidays?from=&to=` | Every employee |
| Cancel | `PATCH /leaves/{leaveId}/cancel` | The employee, or HR |
| Requests waiting for me | `GET /approvals?page=0&size=20` | Reporting manager, HR |
| Approve or reject | `PATCH /leaves/{leaveId}/decision` | Reporting manager, HR |
| Read, save settings | `GET`, `PUT /school/{schoolId}/settings` | HR |
| Leave types | `GET`, `POST /school/{schoolId}/leave-types` | HR |
| Change a leave type | `PUT /school/{schoolId}/leave-types/{typeId}` | HR |
| Add holidays | `POST /school/{schoolId}/holidays` | HR |
| Remove a holiday | `DELETE /school/{schoolId}/holidays/{holidayId}` | HR |
| All leaves | `GET /school/{schoolId}/leaves?status=&userId=&from=&to=` | HR |
| Apply for an employee | `POST /school/{schoolId}/leaves` | HR |
| Balances of all staff | `GET /school/{schoolId}/leave-balances` | HR |
| Sheet of a day | `GET /school/{schoolId}/attendance?date=2026-12-24` | HR |
| Save attendance | `PUT /school/{schoolId}/attendance` | HR |
| Monthly report | `GET /school/{schoolId}/attendance/report?month=2026-12` | HR |

HR means a role with the `HRMS` module, or the IT admin. An employee needs no role and no
module, but the school must have purchased HRMS. Otherwise every call in this table answers
403 to its staff.

The IT admin has no leave of their own, so the `/me` calls and `/approvals` answer 403 to
them. They use the `/school` calls.

## What the UI shows

Call `GET /api/v1/users/me` after login. Never give the `HRMS` module to a teacher only to
show their own leave: it makes them HR.

| Menu | Show it when |
|---|---|
| Apply leave, My leaves, My attendance, Holidays | `hrmsEnabled` is true |
| Team approvals | `hrmsEnabled` is true, and `manager` is true or `modules` has `HRMS` |
| Leave types, all leaves, mark attendance, reports, settings | `modules` has `HRMS` |
| My profile | Always |

| Person | `hrmsEnabled` | `manager` | `HRMS` in `modules` |
|---|---|---|---|
| Teacher | true | false | no |
| Reporting manager | true | true | no |
| HR | true | true or false | yes |
| Anybody in a school without HRMS | false | true or false | no |

The menu only helps the user. The backend checks the same rules on every call.

## Approval

| Leave type | Steps |
|---|---|
| `needsHrApproval: false`, for example casual | `PENDING_MANAGER` → `APPROVED` |
| `needsHrApproval: true`, for example maternity | `PENDING_MANAGER` → `PENDING_HR` → `APPROVED` |

- Without an active reporting manager, HR decides alone. Every user gets a supervisor by
  default (the Super Admin of the school), so in practice this is the leave of the Super
  Admin, or of somebody whose supervisor was blocked or deleted.
- A manager who is also HR approves only once.
- Nobody decides their own leave.
- A rejection at any step ends the request.

## Settings

`PUT /school/14/settings`. Without saved settings: Sunday off, April.

```json
{ "weeklyOffs": ["SATURDAY", "SUNDAY"], "leaveYearStartMonth": 4 }
```

## Leave types

`POST /school/14/leave-types`

```json
{
  "typeName": "Maternity",
  "daysPerYear": 182,
  "needsHrApproval": true,
  "longLeave": true,
  "paid": true
}
```

- `daysPerYear` left out: no limit.
- `longLeave`: weekly offs and holidays inside the leave are counted, and it may cross into
  the next leave year. It counts in the year in which it starts.

`PUT /school/14/leave-types/3` takes the same fields and `"status": "ACTIVE"` or
`"INACTIVE"`. Requests that were already sent keep their old approval steps.

## Holidays

`POST /school/14/holidays`. `endDate` can be left out for one day. Dates that are already
holidays are skipped.

```json
{ "holidayName": "Winter break", "startDate": "2026-12-25", "endDate": "2026-12-31" }
```

```json
{ "message": "Holidays added: 7." }
```

A holiday added later gives the day back: pending and approved leaves on that date count one
day less, and the balance goes up. Weekly offs were never counted, and a long leave such as
maternity counts holidays, so these do not change. A leave that falls completely on holidays
stays, with 0 days. Removing the holiday counts the day again.

## Apply for leave

`POST /me/leaves`

```json
{
  "leaveTypeId": 1,
  "startDate": "2027-01-07",
  "endDate": "2027-01-11",
  "halfDay": false,
  "reason": "Family function"
}
```

`201 Created` (10 January is a Sunday, so four days):

```json
{
  "id": 25,
  "userId": 6,
  "leaveType": "Casual",
  "startDate": "2027-01-07",
  "endDate": "2027-01-11",
  "halfDay": false,
  "days": 4,
  "status": "PENDING_MANAGER"
}
```

HR applies for somebody else with `POST /school/14/leaves` and the same body plus
`"userId": 6`. The normal approval follows.

## Decide

`PATCH /leaves/25/decision`. A note is mandatory for `REJECTED`.

```json
{ "decision": "REJECTED", "note": "Exams are on these days." }
```

```json
{ "id": 25, "status": "REJECTED", "message": "Leave rejected." }
```

`PATCH /leaves/25/cancel` has no body. An employee can cancel until an approved leave
starts. After that, HR can.

## My balance

`GET /me/leave-balance`. Available = days per year - approved - pending.

```json
{
  "leaveYearStart": "2026-04-01",
  "leaveYearEnd": "2027-03-31",
  "balances": [
    {
      "leaveTypeId": 2,
      "leaveType": "Sick",
      "longLeave": false,
      "paid": true,
      "daysPerYear": 10.0,
      "approvedDays": 0.5,
      "pendingDays": 1.0,
      "availableDays": 8.5
    }
  ]
}
```

## Lists of leaves

`GET /me/leaves`, `GET /approvals` and `GET /school/14/leaves` answer a page of:

```json
{
  "id": 5,
  "userId": 6,
  "employeeCode": "EMP-102",
  "employeeName": "Ravi Kumar",
  "leaveTypeId": 1,
  "leaveType": "Casual",
  "startDate": "2027-09-06",
  "endDate": "2027-09-10",
  "halfDay": false,
  "days": 5.0,
  "reason": "Travel",
  "needsHrApproval": false,
  "status": "PENDING_MANAGER",
  "managerName": "Asha Rao",
  "decidedByName": null,
  "decidedAt": null,
  "decisionNote": null,
  "appliedAt": "2026-12-27T06:36:12.544471"
}
```

`status` in the school list takes several values:
`?status=PENDING_MANAGER,PENDING_HR`. All: `PENDING_MANAGER`, `PENDING_HR`, `APPROVED`,
`REJECTED`, `CANCELLED`.

## Attendance

`GET /school/14/attendance?date=2026-12-24`

```json
{
  "date": "2026-12-24",
  "dayOff": null,
  "employees": [
    {
      "userId": 7,
      "employeeCode": "EMP-103",
      "employeeName": "Meena Shah",
      "department": "Science",
      "designation": "Maths Teacher",
      "staffType": "TEACHING",
      "status": "ON_LEAVE",
      "leaveType": "Sick",
      "halfDayLeave": false
    }
  ]
}
```

On a weekly off or holiday, `dayOff` has its name and nobody can be marked. With a
half-day leave, `status` is the other half of the day.

`PUT /school/14/attendance` saves or corrects. If one entry is not allowed, nobody is saved.

```json
{
  "date": "2026-12-24",
  "entries": [
    { "userId": 6, "status": "PRESENT" },
    { "userId": 8, "status": "HALF_DAY" }
  ]
}
```

`GET /school/14/attendance/report?month=2026-12` answers a page of employees, each with
these totals. The last four add up to `workingDays`. This month counts up to today.

```json
{ "workingDays": 22, "presentDays": 20.0, "absentDays": 0.5, "leaveDays": 1.5, "notMarkedDays": 0.0 }
```

`GET /me/attendance?month=2026-12` has the same totals, and every day with its status:
`PRESENT`, `ABSENT`, `HALF_DAY`, `ON_LEAVE`, `HOLIDAY`, `WEEKLY_OFF` or `NOT_MARKED`.

## Errors

Every error has a `message`, see user-management-api.md.

| Status | Example message |
|---|---|
| 400 | There is no working day in these dates. |
| 400 | The leave year ends on 2027-03-31. Please send a separate request for the days after it. |
| 400 | Attendance cannot be marked for a future date. |
| 400 | Invalid value for date. (every date must be a real one from the year 1900 on, such as `2026-12-27`) |
| 403 | Access denied (no HRMS module, another school, or the school has not purchased HRMS) |
| 403 | You cannot decide your own leave. |
| 403 | This leave is waiting for the reporting manager. |
| 404 | The leave request was not found. (also for the leave of another school or team) |
| 409 | Not enough Casual balance. Requested: 2, available: 1. |
| 409 | There is already a leave request for these dates. |
| 409 | Attendance cannot be marked on a day off: Christmas. |
| 409 | Asha Rao is on approved leave. Cancel the leave first if they came to work. |
