# Employee Management Service (EMS)

Spring Boot service owning employees, time entries, attendance, leave, expenses, approvals,
peer feedback, and work tags for the Karya Ledger suite. See `README.md` for feature behavior and
`doc/self-service-access.md` for the authorization model.

## Suite context

- Sibling services under `../karya-ledger/`: `auth-service` (BFF + Keycloak adapter), `payment-service`
  (payroll; built but not deployed), `platform-ui` (browser UI, calls only the BFF).
  `notification-service` owns the inbox and consumes EMS notification events.
- Each service owns its own PostgreSQL database; no shared databases, no cross-service DB access.
- Suite build/deploy tooling: `../karya-ledger/ops/` (`build/`, `deployment/`, `testing/rabbitmq/`).
- The workspace is not a git repository.

## Stack

- Java 21, Spring Boot 4.1, Spring JDBC (`JdbcTemplate` / named-parameter SQL, no JPA), Lombok.
  Jackson 3 (`tools.jackson.databind`).
- PostgreSQL + Flyway (`src/main/resources/db/migration`, V1–V18). `baseline-version: 6`
  because the first six migrations came from the removed Go service.
- Notification transport: Kafka (default), RabbitMQ, or HTTP — `SUITE_MESSAGING_PROVIDER`.
- Migrations run at startup through `spring-boot-starter-flyway`; `flyway-core` alone does nothing
  on Spring Boot 4.
- `specs/api-contract.yaml` is the API compatibility reference.
- Profiles: `production` (port 8443, mTLS server), `notification-http` (mTLS client bundle).

## Commands

```bash
cp .env.example .env && set -a && . ./.env && set +a
mvn test
mvn spring-boot:run          # needs PostgreSQL; Kafka unless EMPLOYEE_NOTIFICATION_OUTBOX_ENABLED=false
mvn -B -ntp package && docker build --build-arg RELEASE_VERSION=0.1.0 -t suite-employee:0.1.0 .
```

## Layout (`src/main/java/com/shreyasks/employeemanagement/`)

Package-per-feature, each with Controller → Service → Repository and request/record types.

| Package | Notes |
|---|---|
| `http` | `InternalApiKeyFilter` (all authorization), `EmployeeAccess` (ownership + recursive manager-tree SQL), request-ID logging filter, `/healthz` |
| `employee` | CRUD, identity linking (admin-only), platform-admin create and corrections (optimistic `updatedAt` check) with audit |
| `timeentry` | Normalized work entries (no overlaps; employee row locked `FOR UPDATE`), derived daily attendance, days and months in `app.ui.timezone` via `BusinessTime`; limits on future, long and leave-day entries, monthly rollup job (advisory lock, dirty-month queue) |
| `attendance`, `holiday` | One status per calendar day (`MonthlyAttendanceService`), computed on read from work, approved leave, holidays and `app.leave.working-days`; nothing is stored. Holidays are changed by `platform_admin` at `/api/v1/admin/holidays`; payroll reads a month at `/api/v1/admin/attendance` |
| `leave`, `expense` | Submissions are `PENDING`; edits resubmit; delete = soft cancel while pending; expense totals count `APPROVED` only |
| `approval` | Routes to nearest eligible manager (never the submitter); fallback `EMPLOYEE_DEFAULT_APPROVER_ID`; only the assigned approver may decide |
| `feedback` | Manager-requested named peer feedback; immutable responses; reviewers isolated from each other |
| `notification`, `integration/*` | Transactional outbox (`notification_outbox`) → broker adapter; at-least-once; dead-letter after max attempts with admin replay + audit |
| `worktag`, `configuration` | Work-tag reference data (`platform_admin` changes it at `/api/v1/admin/work-tags`; a fresh install has none); public UI config from `app.*` in `application.yml` |
| `exception` | `ApiErrorCode` is the single catalog of error codes/statuses |

## Conventions

- **Authorization lives in `InternalApiKeyFilter`.** `CallerAuthenticator` only establishes who is
  calling: `employee.auth.mode` picks gateway headers (default) or access tokens (`jwt`), never both.
  In gateway mode the BFF sends `X-Internal-API-Key`,
  `X-Authenticated-Subject`, `X-Authenticated-Roles`. Every new endpoint must be explicitly
  allow-listed there, otherwise it returns 403. The filter rewrites the `employeeId` query parameter
  to scope list/summary queries; managers must pass an in-tree `employeeId` on global list/summary
  endpoints. Cover changes in `SelfServiceAccessTest`.
- Roles: employee (own data), `manager` (recursive `manager_id` subtree), `platform_admin`
  (only the explicit admin routes; never widens self-service/manager access).
- Errors: throw `ApiException` with an `ApiErrorCode` entry or use `DomainErrors`; never ad-hoc
  codes or status numbers. Responses never echo rejected input values.
- Notifications: call `NotificationService.notify` inside the domain transaction
  (`Propagation.MANDATORY`); it writes to the outbox, never sends directly.
- Logging: structured `event_name key=value` lines. Never log request bodies, tokens, identity
  subjects, contact data, expense amounts, leave reasons, or work descriptions.
- Schema changes: add a new `V{n}__*.sql` migration; never edit applied ones. Rollup/attendance
  tables are derived data — recompute, don't treat as source of truth.
- Never put secrets in `app.*` config; it is served publicly at `GET /api/v1/configuration`.
- Never pass an `Instant` as a JDBC parameter: the PostgreSQL driver rejects it. Use
  `OffsetDateTime` (`TimeEntryRepository.timestamp`) or `Timestamp`.
- Cover new SQL in `database/EmployeeApiDatabaseTest`, which runs the HTTP API against an embedded
  PostgreSQL (test scope only, same release as `../ops/deployment`).

## Known quirks (as of 2026-12-12)

- `/api/v1/notifications*` belongs to Notification Service (the BFF routes it there); EMS
  rejects these paths with 403.
- `PUT`/`DELETE /api/v1/employees/{id}/identity` are `platform_admin`-only; the admin needs no
  linked employee record.
- Actuator lives on the management port (9184, plain HTTP, loopback-published); the API port
  keeps only `/livez`, `/readyz`, `/healthz`. `ManagementPort` lets those requests bypass the key.
- DB pool defaults are 10 max / 2 idle everywhere (`application.yml`, `.env.example`,
  `../ops/deployment`); keep them in step if you change one.
