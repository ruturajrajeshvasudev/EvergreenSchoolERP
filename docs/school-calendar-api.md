# School calendar API

Holidays and school events together. HR manages the holidays, the Super Admin the events.

| Action | Call | Who may do it |
|---|---|---|
| Calendar of a period | `GET /api/v1/calendar/school/{schoolId}?from=&to=` | Everybody of the school |
| Upcoming, for the dashboard | `GET /api/v1/calendar/school/{schoolId}/upcoming?limit=10` | Everybody of the school |
| Create event | `POST /api/v1/calendar/school/{schoolId}/events` | Super Admin, IT admin |
| Update event | `PUT /api/v1/calendar/school/{schoolId}/events/{eventId}` | Super Admin, IT admin |
| Delete event | `DELETE /api/v1/calendar/school/{schoolId}/events/{eventId}` | Super Admin, IT admin |

- Every school has it. No module has to be purchased or selected for a role.
- The UI shows "Create event" when `roles` in `GET /api/v1/users/me` contains `Super Admin`.
  The backend checks the role again on every call. Everybody else gets 403.
- `schoolId` is the `id` of the school. A school user who sends another one gets 403.
- Holidays are added and removed with the HRMS APIs as before, see docs/hrms-api.md.
- An event is not a day off. It changes nothing in leave or attendance.

## Set up once

Back up the database, run the earlier scripts first if they are missing, and then this one
before starting the new version:

`mysql -u root -p evergreen_school < db/migrations/014_school_events.sql`

## Calendar

```bash
curl "http://localhost:8081/api/v1/calendar/school/16?from=2026-12-01&to=2026-12-31" \
  -H "Authorization: Bearer $TOKEN"
```

Without dates it is this month. The period can be at most one year.

```json
[
  {
    "type": "EVENT",
    "eventId": 5,
    "heading": "Annual gathering",
    "description": "In the main hall, parents are invited",
    "startDate": "2026-12-19",
    "endDate": "2026-12-20"
  },
  {
    "type": "HOLIDAY",
    "eventId": null,
    "heading": "Christmas",
    "description": null,
    "startDate": "2026-12-25",
    "endDate": "2027-01-03"
  }
]
```

- Sorted by start date. `endDate` is the same as `startDate` for one day.
- A holiday of several days comes once. Everything with at least one day in the period is in
  the list, with its real dates, so an item can start before `from` or end after `to`.
- `eventId` is only there for an event. Use it to update or delete the event.
- Weekly offs, such as Sundays, are not in the list.

## Upcoming

`GET /api/v1/calendar/school/16/upcoming?limit=5` has the same answer format. What is running
today comes first, then the next items up to one year ahead. `limit` is 1 to 50, normally 10.

## Create event

`heading` (150 characters) and `startDate` are mandatory. `description` (500 characters) and
`endDate` can be left out; without `endDate` it is one day.

`POST /api/v1/calendar/school/16/events`

```json
{
  "heading": "Annual gathering",
  "description": "In the main hall, parents are invited",
  "startDate": "2026-12-19",
  "endDate": "2026-12-20"
}
```

Answer, 201:

```json
{ "id": 5, "message": "Event created successfully." }
```

## Update event

`PUT /api/v1/calendar/school/16/events/5` with the same body. Send all fields: a description
or end date that is left out is removed. Answer, 200:

```json
{ "message": "Event updated successfully." }
```

## Delete event

`DELETE /api/v1/calendar/school/16/events/5`. Answer: 204 without a body. The event is removed
for good.

## Errors

| Status | When |
|---|---|
| 400 | No heading or start date, a text too long, an end date before the start or more than 100 days after it, a period of more than one year, a wrong `limit` |
| 401 | Not logged in |
| 403 | Another school, or not the Super Admin when changing an event |
| 404 | The event is not in this school |
| 409 | The school already has an event with this heading on this start date |

```json
{ "status": 403, "message": "Access denied" }
```
