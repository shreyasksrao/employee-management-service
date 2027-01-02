# Employee Management Service

Canonical Spring Boot/JDBC implementation of the employee management service. The
service preserves the existing API contract and PostgreSQL schema used by the suite.

## Scope

The browser-facing application supports employee self-service and manager team
workspaces. See [role and hierarchy access](doc/self-service-access.md) for
authorization, reporting-tree behavior, and required deployment settings.

- Employee CRUD and Keycloak identity linking.
- Employee leave configuration with date-range CRUD.
- Configurable work-tag CRUD used by time-entry validation and UI dropdowns.
- YAML-backed public platform configuration consumed by the shared UI.
- Time-entry CRUD, filters, and summaries.
- Monthly time-entry rollups for reporting, refreshed daily and after data changes.
- Per-employee daily attendance derived from normalized work-entry records, with a status for every day, a holiday list, and a monthly team view.
- Employee expense CRUD, filters, and summaries.
- Monthly time-entry documents stored as typed JSON arrays in a dedicated table.
- Flyway migrations compatible with the existing employee schema.
- Sign-in through a trusted gateway (`X-Internal-API-Key`) or access tokens from an OpenID Connect
  provider.
- Manager-scoped employee and work-data access through the existing `manager_id`
  adjacency tree and recursive PostgreSQL queries.
- Platform-admin employee corrections with stale-write protection and an audit trail.

## Quick start

With Docker running, start the service and its own PostgreSQL:

```sh
docker compose up --build
```

When `http://localhost:8080/readyz` reports `UP`, create an employee and list them:

```sh
call() {
  curl -H 'X-Internal-API-Key: local-trial-token' \
    -H 'X-Authenticated-Subject: local-admin' \
    -H 'X-Authenticated-Roles: platform_admin' \
    -H 'Content-Type: application/json' "$@"
}
call http://localhost:8080/api/v1/admin/employees -d @docker/sample-employee.json
call http://localhost:8080/api/v1/admin/employees
```

This setup is for local trials only. Whoever holds the API key states the user and roles in
headers, so a real deployment needs either a trusted gateway in front of it or
[access tokens](#signing-in-with-access-tokens). Notifications are stored but not sent. `docker compose down --volumes` removes the trial
and its data.

## Run and test

```sh
cp .env.example .env
set -a
. ./.env
set +a
mvn test
mvn spring-boot:run
```

The service uses the existing `EMPLOYEE_*` environment variable names and defaults to
port `8080`. Set `EMPLOYEE_DATABASE_URL` to the same database used by the Go service
only after taking a backup and validating the migration baseline.

## Signing in with access tokens

By default (`EMPLOYEE_AUTH_MODE=gateway`) the service trusts a gateway that holds
`EMPLOYEE_INTERNAL_API_TOKEN`. With `EMPLOYEE_AUTH_MODE=jwt`, callers instead send
`Authorization: Bearer <access token>` from an OpenID Connect provider such as Keycloak, Auth0,
or Okta. Only one mode is active: in `jwt` mode the API key and the `X-Authenticated-*` headers are
ignored. The access rules are the same in both modes.

| Variable | Default | Meaning |
|---|---|---|
| `EMPLOYEE_AUTH_JWT_ISSUER_URI` | required | The provider's issuer, exactly as in the token's `iss` claim |
| `EMPLOYEE_AUTH_JWT_AUDIENCE` | required | The value in the `aud` claim that marks a token as meant for this API |
| `EMPLOYEE_AUTH_JWT_ROLES_CLAIM` | `roles` | Claim with the user's roles; use dots for a nested claim |
| `EMPLOYEE_AUTH_JWT_MANAGER_ROLE` | `manager` | The provider's name for the manager role |
| `EMPLOYEE_AUTH_JWT_ADMIN_ROLE` | `platform_admin` | The provider's name for the administrator role |
| `EMPLOYEE_AUTH_JWT_SUBJECT_CLAIM` | `sub` | Claim matched with the employee's linked identity |
| `EMPLOYEE_AUTH_JWT_JWK_SET_URI` | discovered | Where to fetch signing keys, if the issuer is not reachable from the service |

For example, with Keycloak realm roles:

```sh
EMPLOYEE_AUTH_MODE=jwt
EMPLOYEE_AUTH_JWT_ISSUER_URI=https://id.example.com/realms/company
EMPLOYEE_AUTH_JWT_AUDIENCE=employee-api
EMPLOYEE_AUTH_JWT_ROLES_CLAIM=realm_access.roles
```

- Register this API with the provider under its own audience. Do not use the login client's ID: ID
  tokens carry it, and they are not meant for calling APIs. Keycloak adds an audience only through
  an audience mapper.
- Use an `https` issuer outside local development, because the signing keys are fetched from there.
- A token must be signed with the provider's public-key algorithm, name this issuer and audience, and
  have an expiry time. A rejected token gets `401`; if the provider cannot be reached, `503`.
- Choose a subject claim whose value never changes or gets reassigned. Okta access tokens, for
  example, carry the login name in `sub` and the permanent user ID in `uid`.
- Signing in does not create an employee. An administrator creates the record, then links it with
  `PUT /api/v1/employees/{id}/identity`; until then the user gets `403 employee_not_linked`.
- A role change takes effect with the user's next token, so keep token lifetimes short.
- The `production` profile also requires client certificates. Set `EMPLOYEE_SERVER_CLIENT_AUTH=none`
  if callers only have tokens. The service sends no CORS headers, so a browser application on
  another origin needs a proxy.

## Container image

The component-owned [`Dockerfile`](Dockerfile) is the canonical image definition used by both
local builds and the suite's Linux packaging pipeline. It expects Java 21, runs as UID/GID
`10001`, writes application logs under `/var/log/employee-management-service`, and handles
Docker's `SIGTERM` through Spring's graceful shutdown. Its base image is configurable with the
`JAVA_IMAGE` build argument; suite packaging reads this from
`ops/build/docker-images/env/build.env` in the separate `karya-ledger` repository.

Build locally after packaging the application:

```sh
mvn -B -ntp package
docker build --build-arg RELEASE_VERSION=0.1.0 -t suite-employee:0.1.0 .
```

For a direct container run, provide the database connection and internal API token through a
protected environment file, mount a writable log directory owned by UID `10001`, and attach the
container to a network where its PostgreSQL service is reachable. Keep the database port private.
The suite deployment script already creates these per-container settings, applies memory/CPU
limits, drops Linux capabilities, uses a read-only root filesystem with a temporary `/tmp`, and
persists the rolling log files outside the container. Container image archives contain no
database, credentials, or deployment-specific configuration.

The image is stateless and can run multiple replicas against the same employee database. Place
replicas behind a reverse proxy/load balancer and assign unique container names; the current
standalone suite tool intentionally manages one employee-service container and does not yet
provide replica orchestration. Size `EMPLOYEE_DB_MAX_POOL_SIZE` per replica so the sum of all
replica pools leaves connection capacity for migrations, administration, and other clients.
The monthly aggregation job uses a PostgreSQL advisory lock so only one replica refreshes a
given scheduled run. Liveness and readiness probes are served on the API port at `/livez` and
`/readyz`. Actuator (health and Prometheus metrics at `/actuator/prometheus`) runs on a separate
plain-HTTP management port, `EMPLOYEE_MANAGEMENT_PORT` (default 9184), which has no
authentication and must only be reachable from the host. Besides the standard JVM, HTTP, Hikari
pool and Tomcat metrics, the service publishes:

- `employee_notification_outbox_pending_messages`, `..._dead_letters_messages` and
  `..._oldest_pending_age_seconds`: outbox backlog, read from the database at scrape time.
- `employee_notification_outbox_publish_attempts_total{result=published|retry|dead_lettered}`.
- `employee_time_entry_aggregation_seconds{outcome=success|skipped|failure}` and
  `employee_time_entry_aggregation_last_success_seconds` (Unix time; 0 until the first success
  after startup).

## Public platform configuration

The shared UI reads non-secret configuration from `GET /api/v1/configuration`.
Default values live in `src/main/resources/application.yml` under `app` and can be
changed in YAML or overridden with a Spring profile/config location. The response
contains branding, pagination, employee option lists, leave types and working days,
expense currencies and tags, time-entry defaults, and feature flags.

The `app.features.payroll-statements` flag controls whether the employee UI shows
the “My payslips” section. It defaults to the `PAYMENT_SERVICE_ENABLED` environment
variable (false); set the same flag on Employee Management and the BFF only after
Payment Service is deployed and configured.

For example, a deployment-specific YAML file can change the UI locale and available
employee statuses:

```yaml
app:
  ui:
    locale: en-US
    timezone: America/New_York
  employee:
    statuses:
      - value: active
        label: Active
      - value: suspended
        label: Suspended
```

Load an external file with Spring's standard configuration mechanism, for example:
`SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/employee-management/application.yml`.
Do not place passwords, API keys, tokens, database URLs, or other secrets in `app`;
this endpoint is intended to be safe for the platform UI to consume.

## Migration safety

Flyway is configured with baseline-on-migrate at version `6`, matching the six Goose
migrations already used by the previous Go service. On an existing database, migration
`V7__create_monthly_time_entry_documents.sql` creates the monthly document table and
backfills it from the legacy `time_entries` rows. Migration
`V8__create_employee_leaves.sql` adds the employee leave configuration table. The legacy
time-entry table is retained during this first phase for rollback and data verification. Migration
`V9__create_work_tags.sql` creates the work-tag configuration table and backfills it from existing
time-entry data.

Migration `V10__create_employee_admin_audit.sql` adds the employee-administration audit log.
Migration `V11__create_monthly_time_entry_aggregates.sql` adds and backfills the monthly
time-entry rollup used by month-level reports. Migration
`V12__separate_attendance_and_work_entries.sql` copies existing monthly JSON work entries
into normalized work-entry rows and creates one derived attendance row per employee/day.
`V13__add_approvals_and_notifications.sql` adds approval metadata and audit history for leave
and expense requests, plus the durable in-app notification store. Migration
`V15__notification_outbox_dead_letters.sql` bounds notification-outbox retries, indexes dead
letters, and adds an append-only audit table for admin replays. Existing leave and expense
rows are migrated as approved so the new workflow does not flood the initial manager inbox.

## Monthly time-entry storage

`employee_work_entries` stores each activity as a normalized record, so one employee can
have multiple non-overlapping work entries on the same date. `employee_attendance` stores
one derived row per employee and calendar day in `app.ui.timezone` (`UTC` by default).
Its check-in is the earliest entry start, check-out is the latest entry end, and total worked time is the sum of entry durations;
unlogged gaps are not counted as work or presumed to be breaks. Attendance rows are
automatically recalculated when a work entry is created, edited, moved to another day, or
deleted. When a day's last work entry is deleted, its derived attendance row is removed.

Start and end times are stored as UTC instants. The organization's time zone,
`APP_UI_TIMEZONE`, decides which day and month an entry belongs to; an entry that runs past
midnight counts on the day it started. Migration `V17__business_timezone_days.sql` moved rows
derived from UTC dates onto this calendar without changing any start or end time. It runs once,
so set `APP_UI_TIMEZONE` before the first start: a later change does not move existing days.

The defaults used to be `Asia/Kolkata`, `en-IN`, and `INR`. A deployment that relied on them must
now set `APP_UI_TIMEZONE=Asia/Kolkata`, `APP_UI_LOCALE=en-IN`, and
`APP_EXPENSE_DEFAULT_CURRENCY=INR` before upgrading, or new work entries will be counted on UTC
days.

Creating or editing a work entry is refused when:

- it ends in the future (5 minutes of clock difference is tolerated);
- it is longer than `APP_TIME_ENTRY_MAX_DURATION_HOURS` (16 by default);
- it overlaps another entry of the same employee;
- it starts on a working day (not a weekend or holiday) covered by the employee's approved leave;
- that day's entries would add up to more than 24 hours.

The read-only `GET /api/v1/attendance?employeeId=...&from=YYYY-MM-DD&to=YYYY-MM-DD`
returns daily attendance records. The time-entry summary also returns `byMonth` totals and
tag breakdowns. Complete months use the monthly rollup table; partial months and months
awaiting refresh are calculated from normalized work-entry records so the API remains
accurate while background work is pending.

Existing monthly JSON documents are retained as legacy migration data; the active APIs
read and write the normalized tables after V12. Historical attendance is marked
`LEGACY_DERIVED`: its first/last times are estimates from old work entries, not proof of
presence during gaps. Leave remains separate and is not converted into an attendance row.

## Attendance statuses and holidays

`GET /api/v1/attendance/month?month=YYYY-MM` returns one entry for each day of the month, plus
totals. Without `employeeId` it is the caller's own month; a manager may name anyone in their
team. `GET /api/v1/attendance/team?month=YYYY-MM` returns the same for all of a manager's direct
and indirect reports. `GET /api/v1/admin/attendance?employeeId=...&month=YYYY-MM` returns anyone's
month to a `platform_admin`; payroll is calculated from it, using `workingDay` (whether the weekday
is worked at the employee's base location) to count the month's paid days. The first rule that fits decides the status:

| Status | When |
| --- | --- |
| `NOT_EMPLOYED` | Before the hire date. For a `terminated` employee also after their last recorded work, because no leaving date is stored. |
| `HOLIDAY` | The date is a holiday for everyone, for the country, or for the base location of the employee on that date. |
| `WEEKEND` | The weekday is not worked at the base location, or not in `APP_WORKING_DAYS` if the location has no working week of its own. |
| `LEAVE` | Approved leave covers the day; `leaveType` says which kind. Pending leave does not count. |
| `PRESENT` | At least `APP_ATTENDANCE_FULL_DAY_HOURS` (8) recorded. |
| `UPCOMING` | Today without a full day yet, or a later day. |
| `HALF_DAY` | At least `APP_ATTENDANCE_HALF_DAY_HOURS` (4) recorded. |
| `ABSENT` | Fewer hours, or none. `workedHours` still shows what was recorded. |

Work on a weekend or holiday keeps the day's status, shows its hours, and counts in
`daysOffWorked`. Statuses are worked out on each request and never stored, so a late work entry,
an approval, a changed holiday, or a changed setting also changes past months. The service does
not start with no working days or with a half day longer than a full day.

### Locations

A platform administrator manages locations in Platform UI: Administration > Locations. Each has an
ISO country code, a name, and optionally its own working week; without one it follows
`APP_WORKING_DAYS`. An employee's base locations are a history by start date, so a move does not
change earlier days. Days before the first base location, and employees without one, follow
`APP_WORKING_DAYS` and only the holidays for everyone. Changing a location itself also changes past
months. All locations share the time zone `APP_UI_TIMEZONE`.

- `GET` and `POST /api/v1/admin/locations`, `PUT` and `DELETE /api/v1/admin/locations/{locationId}`:
  `platform_admin`. A location that employees or holidays use cannot be deleted.
- `GET` and `PUT /api/v1/admin/employees/{employeeId}/base-locations`: `platform_admin`. `PUT`
  replaces the whole history and records the `reason` in the employee's audit history.

`baseLocationId` in `POST /api/v1/admin/employees` sets the first one from the hire date. Employee
records show today's as `baseLocation`.

### Holidays

A holiday is for everyone, for one country (`countryCode`) or for one location (`locationId`), one
per date in each. If several fall on one date, the location's name is shown first, then the
country's. A fresh installation has none, so a platform
administrator adds them in Platform UI: Administration > Holidays, one at a time or by importing a
JSON file with one year's holidays:

```json
{
  "year": 2027,
  "holidays": [
    { "date": "2027-01-26", "name": "Republic Day" },
    { "date": "2027-08-15", "name": "Independence Day" }
  ]
}
```

The administrator chooses in the dialog whom the whole file is for; the API takes that as `countryCode`
or `locationId` next to `year`. The import saves every holiday in the file or, if one is invalid, none. All dates must be in `year`
and appear once. A date the region already has takes the name from the file; holidays that are not in
the file stay, so importing a corrected file again is safe.

- `GET /api/v1/holidays`: any linked employee
- `GET` and `POST /api/v1/admin/holidays`, `PUT` and `DELETE /api/v1/admin/holidays/{holidayId}`:
  `platform_admin`
- `POST /api/v1/admin/holidays/import`: `platform_admin`; returns how many holidays were `added`,
  `renamed` and `unchanged`

The rollup table, `employee_monthly_time_entry_aggregates`, is derived data, not a second
source of truth. Flyway initializes it from existing time-entry documents. Create, update,
and delete operations mark affected months dirty in the same transaction as the source
change. A scheduled job runs daily at 02:15 UTC by default, refreshes dirty months and the
current month from `employee_work_entries`, and uses a PostgreSQL transaction-level advisory
lock so only one service instance runs the job at a time. If a run fails, the transaction
rolls back and dirty months remain queued for the next run. Override the schedule with
`EMPLOYEE_TIME_ENTRY_AGGREGATION_CRON` and `EMPLOYEE_TIME_ENTRY_AGGREGATION_ZONE`.
Month-level reports can read the precomputed series through
`GET /api/v1/time-entries/monthly-summary?fromMonth=2026-01&toMonth=2026-12`; the optional
`employeeId` and `tag` filters follow the same self-service and manager authorization rules
as other time-entry summaries. Dirty months are calculated from source documents on demand.

Work-entry IDs are indexed relational rows, so updates and deletes address a single entry
without scanning monthly JSON documents. New work intervals for an employee cannot overlap;
the employee row is transaction-locked while overlap validation and attendance recalculation
run.

## Employee leave API

Leave is stored separately from the employee profile as a date-range request. The API supports
applying, listing, editing/resubmitting, and cancelling leave:

- `POST /api/v1/employees/{employeeId}/leaves`
- `GET /api/v1/employees/{employeeId}/leaves?from=YYYY-MM-DD&to=YYYY-MM-DD`
- `PUT /api/v1/leaves/{leaveId}`
- `DELETE /api/v1/leaves/{leaveId}`

Leave ranges are inclusive. New requests and edited requests enter `PENDING`; only approved
leave is projected onto the work calendar. `DELETE /api/v1/leaves/{leaveId}` is a soft cancel
and only succeeds while the request is pending. Approval/rejection decisions and cancellations
are retained in `approval_history`.

## Leave and expense approvals

Requests are assigned to the nearest active, identity-linked manager in the employee's reporting
chain. If that manager is also the submitter, routing walks upward to avoid self-approval. When
no eligible manager exists, configure `EMPLOYEE_DEFAULT_APPROVER_ID` with the UUID of an active,
identity-linked manager employee; otherwise the submit request returns `409 approver_not_configured`.
Approvers must also have the Keycloak `manager` role. A decision is allowed only for the request's
currently assigned approver; the service re-checks the assignment and pending state as it records
the decision.

Manager endpoints:

- `GET /api/v1/approvals` — pending requests assigned to the current manager.
- `POST /api/v1/approvals/{leaves|expenses}/{requestId}` — body is `{ "decision": "APPROVE" }`
  or `{ "decision": "REJECT", "comment": "..." }`; rejection requires a reason.

## Manager-requested named peer feedback

A manager starts a review by selecting an employee, a configured category, review instructions, and
one or more named reviewers. The manager may assign eligible employees in their reporting tree,
including themselves; the employee receiving feedback cannot be a reviewer. Each reviewer receives
an independent `PENDING` assignment and submits at most one response. Responses are immutable after
submission. The employee sees completed responses, the initiating manager sees their own requests
and responses, and each reviewer sees only their own assignments. Reviewers cannot see one another's
responses. Request and response notifications are written through the transactional notification
outbox.

- `POST /api/v1/employees/{employeeId}/feedback-requests` — manager-only; body contains `category`,
  `subject` (up to 160 characters), `prompt` (up to 2000 characters), and `reviewerIds` (1–100
  unique employee UUIDs).
- `GET /api/v1/feedback/assigned` — assignments for the authenticated reviewer.
- `POST /api/v1/feedback-requests/{requestId}/response` — submit the assigned reviewer's response
  (`message`, up to 4000 characters); a request can be answered only once.
- `GET /api/v1/feedback/given` — requests initiated by the authenticated manager, one row per
  reviewer assignment.
- `GET /api/v1/feedback/received` — completed feedback responses addressed to the authenticated
  employee.

The service checks manager-tree scope on creation, verifies that every reviewer is active and
identity-linked, and binds responses to the assigned reviewer. Categories are provided to the UI
through `app.feedback.categories` in `application.yml`; customize them per deployment. Set
`APP_FEATURE_FEEDBACK=false` to hide the feature from the UI. Feedback rows are retained with their
employee references, so an employee involved in a feedback request cannot be deleted until that
history is explicitly handled.

## Notification event integration

Approval workflow changes append a versioned `notification.requested` event to the
`notification_outbox` table in the same transaction as the domain change. A selected transport
adapter publishes due events; the row is marked published only after Kafka acknowledges the send,
RabbitMQ confirms it, or the Notification Service returns `202` after durably spooling the JSON
event. Failures receive bounded outbox retries. This is at-least-once delivery; consumers deduplicate
using the stable event ID. After `EMPLOYEE_NOTIFICATION_OUTBOX_MAX_ATTEMPTS` (default 25), a
message is moved to a dead-letter state and is no longer claimed automatically. Platform admins
can inspect it at `GET /api/v1/admin/notification-outbox/dead-letters` and replay with
`POST /api/v1/admin/notification-outbox/dead-letters/{id}/replay`, supplying a 10–500 character
reason. Replay resets the attempt counter and writes an actor/reason/request-ID audit record.
Read that history at `GET /api/v1/admin/notification-outbox/dead-letters/{id}/audit`. These
endpoints require the trusted BFF to forward the `platform_admin` role; payloads are never included
in the listing response.

`SUITE_MESSAGING_PROVIDER` selects `kafka` (default), `rabbitmq`, or `http` in Employee Management.
Kafka uses `EMPLOYEE_KAFKA_BOOTSTRAP_SERVERS` and Spring Kafka's `SPRING_KAFKA_PROPERTIES_*`
security settings. RabbitMQ uses Spring AMQP's `SPRING_RABBITMQ_*` connection settings.
`SUITE_NOTIFICATION_DESTINATION` and `SUITE_NOTIFICATION_ROUTING_KEY` configure the destination
for the selected transport.

For a single-node Notification Service file-spool deployment, set the Employee Management
transport to `http`, set `SUITE_NOTIFICATION_DESTINATION` to the service’s
`/internal/v1/notification-intents` endpoint, and provide the same
`NOTIFICATION_INGRESS_API_TOKEN` and `NOTIFICATION_INGRESS_API_TOKEN_HEADER` on both services. For
production mTLS, set `SPRING_PROFILES_ACTIVE=production,notification-http` and mount the producer
certificate, private key, and Notification Service CA read-only at the paths configured by
`NOTIFICATION_CLIENT_TLS_CERTIFICATE`, `NOTIFICATION_CLIENT_TLS_PRIVATE_KEY`, and
`NOTIFICATION_SERVER_TLS_CA_CERTIFICATE` (defaults under
`/run/secrets/notification-client/`). Set `NOTIFICATION_CLIENT_TLS_CERTIFICATE` to a client
certificate trusted by Notification Service, and set the CA variable to the CA that issued the
Notification Service's server certificate. Configure Notification Service itself with
`NOTIFICATION_MESSAGING_PROVIDER=file-spool` and its own server-side mTLS certificate settings.

Employee Management does not store or serve the notification inbox; the separate Notification
Service exposes inbox APIs through the BFF. The event contract and deployment guide are in
`notification-service/docs/architecture.md` in the separate `karya-ledger` repository.

## Expense approvals and reporting

New expenses are submitted as `PENDING`; edits resubmit them for approval. Deleting a pending
expense is a soft cancellation, while decided expenses cannot be cancelled. The expense list
includes approval state. Expense summaries and report totals include only `APPROVED` records so
unreviewed or rejected claims do not appear as approved spend.

## Configurable work-tag API

Work tags are stored in the service database and populate the UI dropdowns. Creating or
updating a time entry requires the selected tag to be configured. A fresh installation has no
tags, so a platform administrator must add at least one before anyone can record work (Platform UI:
Administration > Work tags). The API supports:

- `GET /api/v1/work-tags`: any linked employee
- `GET` and `POST /api/v1/admin/work-tags`: `platform_admin`
- `PUT` and `DELETE /api/v1/admin/work-tags/{workTagId}`: `platform_admin`
- `POST /api/v1/admin/work-tags/import`: `platform_admin`; returns how many tags were `added`,
  `updated` and `unchanged`

An administrator can also import several tags at once from a JSON file:

```json
{
  "workTags": [
    { "name": "development", "description": "Building and fixing software" },
    { "name": "meetings" }
  ]
}
```

The import saves every tag in the file or, if one is invalid, none. A name may appear once. A tag
already in the list takes the description from the file, or keeps its own when the file gives none;
tags that are not in the file stay.

Names are stored in lower case. Renaming a tag changes it for new entries only.

Deleting a tag removes it from future dropdowns and time-entry requests; existing historical
time entries retain their stored tag value.

## Platform-admin employee API

Platform administrators can search and read employee records, submit a validated full-record
correction, and inspect the append-only correction audit history. The correction request requires
a reason and the `updatedAt` value returned when the record was read; stale edits return `409`
instead of overwriting a newer change. Audit entries capture the actor subject, action, reason,
request ID, and changed field names, but not old or new field values.

Administrators can also create an employee anywhere in the organization with
`POST /api/v1/admin/employees`, body `{ "reason": "...", "employee": { ...EmployeeRequest } }`.
This is how a fresh installation gets its first employee: no manager-scoped route can create one
until a linked manager exists. Omit `managerId` for a top-level employee, then link the sign-in
account with `PUT /api/v1/employees/{employeeId}/identity`. The audit entry uses action
`employee.created` and lists the populated field names.

When called through the BFF, the routes are:

- `GET /api/v1/services/employees/api/v1/admin/employees`
- `POST /api/v1/services/employees/api/v1/admin/employees`
- `GET /api/v1/services/employees/api/v1/admin/employees/{employeeId}`
- `PUT /api/v1/services/employees/api/v1/admin/employees/{employeeId}`
- `GET /api/v1/services/employees/api/v1/admin/employees/{employeeId}/audit`

The employee service requires the trusted internal API key and the BFF-derived
`platform_admin` role. Admin access is limited to these explicit routes; it does not expand
access to self-service or manager endpoints. Employee data validation and manager-tree integrity
checks still apply. This first phase does not provide hard-delete, archive/restore, or arbitrary
database override operations.

The API contract is available at `specs/api-contract.yaml` and is the compatibility
reference for this service.

## Error handling

All service errors use the nested `ApiErrorResponse` envelope documented in the API
contract. The single source of truth for stable error codes, HTTP statuses, and public
descriptions is `src/main/java/com/shreyasks/employeemanagement/exception/ApiErrorCode.java`.
Feature code should throw `ApiException` using a catalog entry or use `DomainErrors` for
common validation and domain cases; avoid adding ad-hoc codes or status numbers.

Example:

```json
{
  "error": {
    "code": "time_entry_overlap",
    "message": "Work entries for one employee cannot overlap.",
    "description": "Work entries for one employee cannot overlap.",
    "details": []
  }
}
```

Request validation responses may include safe field-level messages in `details`. They
never include rejected input values. Unexpected exceptions return a generic `internal_error`
to callers while the full exception is written to the service log.

## Logging and diagnostics

The request filter records method, path, HTTP status, and duration for each API request.
It creates or validates an `X-Request-ID`, returns it in the response, and places it in
the logging context so request, service-operation, and exception logs can be correlated.
Feature services log completed create/update/delete operations and useful read counts;
database constraint translation and authorization rejection paths emit sanitized warning
events. Unexpected exceptions include stack traces in the service log but not in API
responses.

Logs are written to the console and, by default, to
`logs/employee-management-service.log`. `EMPLOYEE_LOG_FILE` changes the active file,
`EMPLOYEE_LOG_DIR` selects the archive directory, and `EMPLOYEE_LOG_LEVEL` controls the
service package level. Rolling files are capped at 25 MB each, retained for 30 days, and
limited to 1 GB total. Do not log request bodies, passwords, API tokens, identity subjects,
employee contact data, expense amounts, leave reasons, or work descriptions.
