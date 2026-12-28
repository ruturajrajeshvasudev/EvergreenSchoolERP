# API test report, 28 December 2026

**368 tests were run with Maven: 368 passed, 0 failed, 0 skipped.** All 113 APIs have at least one
real successful call, and none answered with a 5xx error in 4,115 calls.

| | Before | After |
|---|---|---|
| Tests | 97 | 368 |
| Passed | 96 | 368 |
| APIs called over HTTP by Maven tests | 0 of 113 | 113 of 113 |
| Line coverage | not measured | 96.9% (4,222 of 4,356) |
| Branch coverage | not measured | 83.8% (1,253 of 1,496) |

The one failure before was `contextLoads`, which stopped because `JWT_SECRET` was not set.

## How it was run

- Java 21, Maven 3.9.11 in offline mode, MySQL 8.0.46, on a separate Linux machine and **not on your
  Mac**. The libraries were copied from the Mac's Maven repository.
- The database was made for the tests from `db/new_installation.sql`. No existing database was opened.
- The suite ran in normal and in reverse order. The reverse run had 362 tests; six were added later.
- To see whether the security tests can fail, three protections were removed for a moment: a role
  check, a school check and a school filter in SQL. All three were noticed.
- `e2e/audit_flow.py` of this project, which is older than this work, also ran against the fixed
  backend: 1,676 checks, 0 failed.

## Bugs that were fixed

Bugs 1 to 4 each have a test that failed before the fix. Bug 5 has a test that every other database is refused.

| # | What happened | Now | Fix |
|---|---|---|---|
| 1 | A number was accepted as a date. A due date of `7` was saved as 1970-01-08 | 400 | `DateInputConfig` |
| 2 | A number was accepted as a fixed value. Payment mode `0` was saved as CASH | 400 | `application.properties` |
| 3 | An ID with decimals was cut off. Fee `1.9` took the payment for fee 1 | 400 | `application.properties` |
| 4 | A broken URL such as `?search=%ff` answered 500 and was saved as a backend error | 400 | `GlobalExceptionHandler` |
| 5 | `mvn test` opened the development database, with `ddl-auto=update`, so a test run could change its tables | A database of its own | `src/test/resources`, `IsolatedTestDatabase` |

Correct requests get the same answers as before. One difference: a whole number that is sent with
decimals, such as `40.0`, now gets 400 too. JavaScript sends `40`, so a web UI is not affected.

## Needs your decision

**Somebody with `ROLE_MANAGEMENT` can give themselves every module.** Confirmed by a call: an employee
with only that module added `FEE_MGMT` to their own role and could open the fees at once. They could
also remove all modules from the Super Admin role. Changing one's own *roles* is refused on purpose,
but this way around it is open. It was not changed, because the Super Admin may need exactly this to
switch on a module that the school has just purchased.

Suggestion: only the IT admin and the Super Admin may change the modules of a role that they hold
themselves, or of the Super Admin role.

## Smaller things that were found and not changed

- A date with a time is accepted and the time is dropped. `2014-05-01T18:30:00Z` is 2 May in India,
  but 1 May is saved. Check that the UI never sends `toISOString()`.
- A name of only a no-break space or an invisible character is accepted, for example as a class name.
- HR can approve the leave of a deleted employee by its ID, although it is not in the approvals list.
- When the weekly offs change, leaves that were already requested keep their old number of days.
- Holidays with only `from=` in a later year give an empty list, because `to` is then the end of this year.
- More than five logins of one person at the very same moment: some get 429, also with the right password.

## What is still missing

| Not tested | Why it matters |
|---|---|
| Run on your Mac with `./mvnw test` | The first run there makes the database `evergreen_test`, and downloads JaCoCo parts if they are missing |
| Upgrade with `db/migrations` 001 to 016 | Only the new installation was tested, not an upgrade of old data |
| Database goes down in the middle of a request | The 503 answers are only covered by unit tests, and not in the login filter |
| `prod` profile: HTTPS, secure cookies, nginx in front | The settings for a proxy were not run |
| Load over a longer time, and large schools | The parallel tests use up to 5 calls at the same moment |
| More than one server | The rate limits are in memory, so each server would count alone |
| Logins that wait 20 seconds for a free processor | Not run |

The largest uncovered parts are special cases in `ExamMarkServiceImpl`, `UserServiceImpl` and the
database error handling in `JwtAuthenticationFilter`. Details: `target/site/jacoco/index.html`.

The skill suggests Testcontainers. There was no Docker for this run, so the tests use a local MySQL
instead, which is also the real database and not an imitation.

## Results by test class

| Test class | Tests | Passed | Failed |
|---|---|---|---|
| `EvergreenschoolApplicationTests` | 1 | 1 | 0 |
| `api.AcademicApiTest` | 13 | 13 | 0 |
| `api.AuthApiTest` | 14 | 14 | 0 |
| `api.CalendarApiTest` | 3 | 3 | 0 |
| `api.ClassAttendanceApiTest` | 5 | 5 | 0 |
| `api.ErrorHandlingApiTest` | 24 | 24 | 0 |
| `api.ExamApiTest` | 10 | 10 | 0 |
| `api.FeeApiTest` | 13 | 13 | 0 |
| `api.HrmsApiTest` | 13 | 13 | 0 |
| `api.IsolatedTestDatabaseTest` | 11 | 11 | 0 |
| `api.RateLimitApiTest` | 1 | 1 | 0 |
| `api.SchoolAndRoleApiTest` | 9 | 9 | 0 |
| `api.SecurityMatrixTest` | 115 | 115 | 0 |
| `api.StudentApiTest` | 11 | 11 | 0 |
| `api.TimetableApiTest` | 11 | 11 | 0 |
| `api.UpdateValidationApiTest` | 6 | 6 | 0 |
| `api.UserApiTest` | 11 | 11 | 0 |
| `api.YearChangeApiTest` | 1 | 1 | 0 |
| `config.DateInputConfigTest` | 5 | 5 | 0 |
| `exception.GlobalExceptionHandlerTest` | 5 | 5 | 0 |
| `security.JwtAuthenticationFilterTest` | 10 | 10 | 0 |
| `security.QueuedPasswordEncoderTest` | 1 | 1 | 0 |
| `security.RateLimitTest` | 11 | 11 | 0 |
| `service.RefreshTokenTest` | 4 | 4 | 0 |
| `service.impl.AcademicServicesTest` | 9 | 9 | 0 |
| `service.impl.CommonExceptionCaptureServiceImplTest` | 7 | 7 | 0 |
| `service.impl.ExamServicesTest` | 10 | 10 | 0 |
| `service.impl.FeeServicesTest` | 8 | 8 | 0 |
| `service.impl.HrmsServicesTest` | 6 | 6 | 0 |
| `service.impl.StudentServiceImplTest` | 5 | 5 | 0 |
| `service.impl.TimetableServicesTest` | 4 | 4 | 0 |
| `service.impl.UserServiceImplTest` | 11 | 11 | 0 |

## Calls by API

How often each API gave each answer. 400 is a wrong value, 401 no login, 403 no permission, 404 not
found (also: belongs to another school), 409 a conflict. "–" means that this did not happen. An API
without a body has few or no 400 answers.

| API | 2xx | 400 | 401 | 403 | 404 | 409 |
|---|---|---|---|---|---|---|
| `GET /api/auth/csrf` | 165 | – | – | – | – | – |
| `POST /api/auth/login` | 137 | 4 | 11 | – | – | – |
| `POST /api/auth/logout` | 2 | – | – | – | – | – |
| `POST /api/auth/logout-all` | 1 | – | 4 | – | – | – |
| `GET /api/auth/me` | 18 | – | 4 | – | – | – |
| `POST /api/auth/refresh` | 3 | – | 7 | – | – | – |
| `POST /api/auth/register` | 1 | 1 | – | 2 | – | 1 |
| `GET /api/v1/academics/school/{schoolId}/classes` | 6 | 1 | 4 | 14 | 2 | – |
| `POST /api/v1/academics/school/{schoolId}/classes` | 66 | 11 | 4 | 14 | 3 | 5 |
| `PUT /api/v1/academics/school/{schoolId}/classes/{classId}` | 2 | 1 | 4 | 14 | 5 | 3 |
| `PATCH /api/v1/academics/school/{schoolId}/classes/{classId}/class-teacher` | 1 | 1 | 4 | 14 | 9 | 2 |
| `GET /api/v1/academics/school/{schoolId}/options` | 8 | 1 | 4 | 11 | 2 | – |
| `GET /api/v1/academics/school/{schoolId}/subjects` | 4 | 1 | 4 | 14 | 2 | – |
| `POST /api/v1/academics/school/{schoolId}/subjects` | 33 | 1 | 4 | 14 | 7 | 2 |
| `GET /api/v1/academics/school/{schoolId}/subjects/mine` | 16 | – | 4 | 1 | – | – |
| `GET /api/v1/academics/school/{schoolId}/subjects/teachers` | 4 | – | 4 | 14 | – | – |
| `GET /api/v1/academics/school/{schoolId}/subjects/teachers/{teacherId}` | 1 | – | 4 | 14 | 5 | – |
| `PUT /api/v1/academics/school/{schoolId}/subjects/{subjectId}` | 1 | 1 | 4 | 14 | 5 | – |
| `PATCH /api/v1/academics/school/{schoolId}/subjects/{subjectId}/teacher` | 1 | 1 | 4 | 14 | 7 | 2 |
| `GET /api/v1/academics/school/{schoolId}/summary` | 6 | 1 | 4 | 14 | 3 | – |
| `GET /api/v1/academics/school/{schoolId}/years` | 4 | – | 4 | 14 | – | – |
| `PUT /api/v1/attendance/classes/{classId}` | 9 | 5 | 4 | 18 | – | 2 |
| `GET /api/v1/attendance/classes/{classId}/students` | 4 | – | 4 | 23 | – | – |
| `GET /api/v1/calendar/school/{schoolId}` | 19 | 4 | 4 | 1 | 1 | – |
| `POST /api/v1/calendar/school/{schoolId}/events` | 8 | 5 | 4 | 14 | – | 1 |
| `DELETE /api/v1/calendar/school/{schoolId}/events/{eventId}` | 1 | – | 4 | 14 | 4 | – |
| `PUT /api/v1/calendar/school/{schoolId}/events/{eventId}` | 1 | 3 | 4 | 14 | 4 | 1 |
| `GET /api/v1/calendar/school/{schoolId}/upcoming` | 16 | 2 | 4 | 1 | – | – |
| `GET /api/v1/exams/school/{schoolId}` | 18 | – | 4 | 2 | 2 | – |
| `POST /api/v1/exams/school/{schoolId}` | 17 | 13 | 4 | 15 | 6 | 1 |
| `GET /api/v1/exams/school/{schoolId}/grades` | 19 | – | 4 | 2 | 2 | – |
| `PUT /api/v1/exams/school/{schoolId}/grades` | 8 | 5 | 4 | 15 | 3 | 2 |
| `DELETE /api/v1/exams/school/{schoolId}/{examId}` | 1 | – | 4 | 15 | 4 | 1 |
| `GET /api/v1/exams/school/{schoolId}/{examId}` | 1 | – | 4 | 15 | 4 | – |
| `PUT /api/v1/exams/school/{schoolId}/{examId}` | 3 | 3 | 4 | 15 | 5 | 2 |
| `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}` | 1 | – | 4 | 19 | 4 | – |
| `POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/lock` | 8 | – | 4 | 16 | 3 | 2 |
| `POST /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/reopen` | 1 | – | 4 | 16 | 3 | 2 |
| `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/results` | 4 | – | 4 | 16 | 3 | 1 |
| `PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects` | 16 | 5 | 4 | 16 | 3 | 3 |
| `GET /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks` | 2 | – | 4 | 16 | 4 | 1 |
| `PUT /api/v1/exams/school/{schoolId}/{examId}/classes/{classId}/subjects/{subjectId}/marks` | 13 | 9 | 4 | 16 | 3 | 2 |
| `POST /api/v1/exams/school/{schoolId}/{examId}/open` | 16 | – | 4 | 15 | 4 | 1 |
| `GET /api/v1/exams/school/{schoolId}/{examId}/students/{studentId}/report-card` | 2 | – | 4 | 15 | 5 | – |
| `POST /api/v1/fees/school/{schoolId}/assignments` | 24 | 6 | 4 | 14 | 5 | 2 |
| `GET /api/v1/fees/school/{schoolId}/payments` | 7 | 2 | 4 | 14 | – | – |
| `POST /api/v1/fees/school/{schoolId}/payments` | 15 | 20 | 4 | 14 | 7 | 7 |
| `GET /api/v1/fees/school/{schoolId}/structures` | 6 | – | 4 | 14 | 2 | – |
| `POST /api/v1/fees/school/{schoolId}/structures` | 20 | 10 | 4 | 14 | 7 | 1 |
| `PUT /api/v1/fees/school/{schoolId}/structures/{structureId}` | 2 | 1 | 4 | 14 | 7 | 1 |
| `GET /api/v1/fees/school/{schoolId}/structures/{structureId}/students` | 2 | – | 4 | 14 | 5 | – |
| `PUT /api/v1/fees/school/{schoolId}/student-fees/{studentFeeId}` | 2 | 3 | 4 | 14 | 5 | 2 |
| `GET /api/v1/fees/school/{schoolId}/students` | 6 | – | 4 | 14 | – | – |
| `GET /api/v1/fees/school/{schoolId}/students/{studentId}` | 3 | – | 4 | 14 | 5 | – |
| `GET /api/v1/fees/school/{schoolId}/types` | 12 | – | 4 | 16 | – | – |
| `POST /api/v1/fees/school/{schoolId}/types` | 31 | 2 | 4 | 14 | – | 1 |
| `PUT /api/v1/fees/school/{schoolId}/types/{typeId}` | 1 | 3 | 4 | 14 | 5 | 3 |
| `GET /api/v1/hrms/approvals` | 16 | – | 4 | 2 | – | – |
| `PATCH /api/v1/hrms/leaves/{leaveId}/cancel` | 2 | – | 4 | 1 | 18 | 2 |
| `PATCH /api/v1/hrms/leaves/{leaveId}/decision` | 5 | 2 | 4 | 4 | 19 | 1 |
| `GET /api/v1/hrms/me/attendance` | 16 | – | 4 | 2 | – | – |
| `GET /api/v1/hrms/me/leave-balance` | 16 | – | 4 | 2 | – | – |
| `GET /api/v1/hrms/me/leaves` | 15 | – | 4 | 2 | – | – |
| `POST /api/v1/hrms/me/leaves` | 7 | 26 | 4 | 2 | – | 4 |
| `GET /api/v1/hrms/school/{schoolId}/attendance` | 4 | – | 4 | 14 | – | – |
| `PUT /api/v1/hrms/school/{schoolId}/attendance` | 7 | 8 | 4 | 14 | – | 2 |
| `GET /api/v1/hrms/school/{schoolId}/attendance/report` | 4 | 2 | 4 | 14 | – | – |
| `GET /api/v1/hrms/school/{schoolId}/holidays` | 16 | 1 | 4 | 2 | – | – |
| `POST /api/v1/hrms/school/{schoolId}/holidays` | 9 | 3 | 4 | 14 | – | 3 |
| `DELETE /api/v1/hrms/school/{schoolId}/holidays/{holidayId}` | 2 | – | 4 | 14 | 5 | – |
| `GET /api/v1/hrms/school/{schoolId}/leave-balances` | 4 | – | 4 | 14 | – | – |
| `GET /api/v1/hrms/school/{schoolId}/leave-types` | 4 | – | 4 | 14 | – | – |
| `POST /api/v1/hrms/school/{schoolId}/leave-types` | 11 | 5 | 4 | 14 | – | 1 |
| `PUT /api/v1/hrms/school/{schoolId}/leave-types/{typeId}` | 1 | 3 | 4 | 14 | 5 | 1 |
| `GET /api/v1/hrms/school/{schoolId}/leaves` | 7 | 1 | 4 | 14 | – | – |
| `POST /api/v1/hrms/school/{schoolId}/leaves` | 6 | 9 | 4 | 14 | 5 | – |
| `GET /api/v1/hrms/school/{schoolId}/settings` | 5 | – | 4 | 14 | – | – |
| `PUT /api/v1/hrms/school/{schoolId}/settings` | 9 | 5 | 4 | 14 | – | – |
| `GET /api/v1/modules` | 3 | – | 4 | 15 | – | – |
| `GET /api/v1/school-modules/{schoolId}` | 4 | – | 4 | 14 | 1 | – |
| `GET /api/v1/school-roles/school/{schoolId}` | 4 | – | 4 | 14 | – | – |
| `POST /api/v1/school-roles/school/{schoolId}` | 65 | 2 | 4 | 15 | 1 | 3 |
| `GET /api/v1/school-roles/school/{schoolId}/{roleId}` | 3 | – | 4 | 14 | 5 | – |
| `PUT /api/v1/school-roles/school/{schoolId}/{roleId}` | 3 | 1 | 4 | 14 | 5 | 3 |
| `GET /api/v1/school-roles/{roleId}/modules` | 4 | – | 4 | 13 | 7 | – |
| `PUT /api/v1/school-roles/{roleId}/modules` | 64 | 4 | 4 | 13 | 6 | – |
| `GET /api/v1/schools` | 4 | 7 | 4 | 15 | – | – |
| `POST /api/v1/schools` | 39 | 20 | 4 | 15 | – | 1 |
| `DELETE /api/v1/schools/{id}` | 1 | – | 4 | 17 | 2 | – |
| `GET /api/v1/schools/{id}` | 20 | 2 | 4 | 3 | 1 | – |
| `PUT /api/v1/schools/{id}` | 7 | 4 | 4 | 17 | 1 | 1 |
| `GET /api/v1/students/school/{schoolId}` | 11 | 4 | 4 | 14 | – | – |
| `POST /api/v1/students/school/{schoolId}` | 73 | 43 | 4 | 14 | 5 | 7 |
| `GET /api/v1/students/school/{schoolId}/{studentId}` | 14 | 2 | 4 | 14 | 6 | – |
| `PUT /api/v1/students/school/{schoolId}/{studentId}` | 2 | 4 | 4 | 14 | 6 | – |
| `PATCH /api/v1/students/school/{schoolId}/{studentId}/status` | 4 | 2 | 4 | 14 | 5 | – |
| `GET /api/v1/timetable/school/{schoolId}/classes/{classId}` | 1 | – | 4 | 2 | 17 | – |
| `POST /api/v1/timetable/school/{schoolId}/classes/{classId}/slots` | 10 | 6 | 4 | 3 | 16 | 7 |
| `DELETE /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | 1 | – | 4 | 2 | 17 | – |
| `PUT /api/v1/timetable/school/{schoolId}/classes/{classId}/slots/{slotId}` | 1 | 3 | 4 | 2 | 17 | 1 |
| `GET /api/v1/timetable/school/{schoolId}/teachers/{teacherId}` | 1 | – | 4 | 2 | 17 | – |
| `GET /api/v1/timetable/school/{schoolId}/timings` | 25 | – | 4 | 2 | 3 | – |
| `POST /api/v1/timetable/school/{schoolId}/timings` | 9 | 18 | 4 | 15 | 1 | 3 |
| `PUT /api/v1/timetable/school/{schoolId}/timings` | 4 | 2 | 4 | 16 | 4 | 2 |
| `POST /api/v1/users` | 129 | 27 | 4 | 15 | 1 | 7 |
| `GET /api/v1/users/me` | 35 | – | 4 | – | – | – |
| `PUT /api/v1/users/me/password` | 1 | 18 | 4 | – | – | – |
| `GET /api/v1/users/school/{schoolId}` | 6 | 3 | 4 | 13 | 1 | – |
| `DELETE /api/v1/users/{id}` | 1 | 1 | 4 | 14 | 6 | – |
| `GET /api/v1/users/{id}` | 4 | 1 | 4 | 12 | 8 | – |
| `PUT /api/v1/users/{id}` | 5 | 6 | 4 | 16 | 6 | – |
| `PATCH /api/v1/users/{id}/block` | 3 | 1 | 4 | 14 | 5 | 1 |
| `PATCH /api/v1/users/{id}/unblock` | 1 | – | 4 | 13 | 5 | 2 |
