# Tests

`./mvnw test` runs everything. It needs Java 21 and a local MySQL 8, nothing else.

| Result | File |
|---|---|
| Passed and failed tests | `target/surefire-reports/` |
| How much of the code was run | `target/site/jacoco/index.html` |
| Which status codes every API really gave | `target/api-endpoint-coverage.tsv` |

## The database of the tests

The tests never use `evergreen_school`. They have a database of their own, `evergreen_test`,
which is **deleted and made again** from `db/new_installation.sql` at the start of every run.
`IsolatedTestDatabase` stops the run when the name does not start with `evergreen_test`, or when
the server is not this computer.

The user and the password are those of the backend (`DB_USERNAME`, and `DB_PASSWORD` in
`local.properties`). For others, set `TEST_DB_HOST`, `TEST_DB_PORT`, `TEST_DB_NAME`,
`TEST_DB_USERNAME` and `TEST_DB_PASSWORD`. The user must be allowed to make a database.

Only one run at a time can use the same database.

## Where a test belongs

- `api/`: real HTTP calls to the running backend with a real MySQL. Every class makes its own
  schools with `TestSchool`, or with `FullSchool` for one record of everything.
- `service/`, `security/`, `config/`, `exception/`: one class alone, without Spring or a database.

## A new API

`SecurityMatrixTest.everyApiIsInTheList` fails until the API is in `api/support/Endpoints.java`.
That one line gives it the tests without a login, for every role, and from another school. Then
add tests for its own rules to the class of its module.
