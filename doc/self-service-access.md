# Employee self-service access

The normal suite UI is a personal workspace. Employees can read their linked
profile and create, read, update, and delete their own time entries, leave records,
and expenses. Users with the Keycloak `auth-api` client role `manager` can also read
and manage employees and work records in their direct and indirect reporting tree.
Identity linking remains reserved for platform administration.

This document describes the default `gateway` mode. The service can also accept access tokens
directly; see "Signing in with access tokens" in the [README](../README.md). The ownership,
manager, and administrator rules below apply to both.

## Request flow

1. The browser signs in through the auth BFF's OIDC session.
2. The UI calls `/api/v1/auth/me`, then
   `/api/v1/services/employees/api/v1/employees/me`.
3. The BFF relays the request to EMS with its server-held `X-Internal-API-Key`
   `X-Authenticated-Subject` and `X-Authenticated-Roles` from the authenticated OIDC
   principal. Browser-supplied identity headers, roles, cookies, and authorization
   headers are discarded. CSRF protection applies to gateway mutations.
4. EMS resolves `employees.identity_user_id` to exactly one employee. It rejects
   unlinked identities and restricts paths, record IDs, list queries, and summary
   queries to that employee. The `manager` role expands the allowed employee set to
   the recursive `manager_id` subtree. Managers must specify a team employee when
   using global time/expense list and summary endpoints. Conflicting or duplicate
   employee filters outside the permitted scope are rejected.
   `GET /api/v1/attendance/team` needs the `manager` role and always returns the caller's own
   subtree; `GET /api/v1/attendance/month` without an `employeeId` returns the caller's own month.
   `GET /api/v1/admin/attendance` returns any employee's month to a `platform_admin`, for payroll.

Work tags, holidays, and public UI configuration remain shared read-only reference data.
The BFF contains no employee models or ownership rules; EMS owns those rules and
its database. The current identity linkage assumes one configured OIDC issuer.
Changing issuers requires reviewing the existing subject mappings first.

Platform administrators may use the dedicated employee-administration API through the same
BFF gateway. EMS accepts these requests only with the trusted internal credential and the
BFF-derived `platform_admin` role. Admin list/read, correction, and audit routes are explicitly
allow-listed; this role does not bypass authorization on employee self-service or manager routes.

## Deployment

- Configure the same long random `EMPLOYEE_INTERNAL_API_TOKEN` on EMS and the BFF.
  Empty tokens deny employee API access; they no longer disable authentication.
- Configure `EMPLOYEE_SERVICE_URL` on the BFF: `http://127.0.0.1:8080` for local
  development or `http://employee-service:8080` on the suite container network.
- Set the BFF `FRONTEND_URL` to the actual UI origin (locally port 5174), and ensure
  the provider permits the BFF callback and post-logout URLs.
- Route browser API calls through the BFF. Vite and the suite Nginx configuration
  now do this. Do not expose EMS directly to untrusted networks. Use private
  container networking, and TLS for service traffic across hosts.
- Restart/redeploy both Java services and the UI proxy together. The standalone
  identity deployment script carries the new variables into the BFF env file.

Existing employees must already have `identity_user_id` equal to the user's OIDC
`sub` (Keycloak user ID). Email and username are not used to infer ownership. Users
without a link receive `403 employee_not_linked` on self-service routes. Platform
administrators can correct employee profile data through the audited API. Never expose
identity linking as a self-service action.

## Roles and tree storage

The BFF sends only authorities derived from the OIDC-authenticated session. EMS
accepts the manager and platform-admin roles only alongside the shared internal API
key. The UI never supplies an authoritative role value. A manager can create employees under them or
reparent employees only within their own subtree; cycles and moving reports outside
the tree are rejected. Deleting an employee with reports returns `409` until those
reports are reassigned.

`employees.manager_id` is already an indexed adjacency-list representation of the
organization tree. It keeps each employee row canonical and makes manager changes
simple; recursive CTEs resolve direct and indirect reports on demand. A duplicated
nested JSON tree would become stale when a manager changes.

Admin corrections require a reason and the record's current `updatedAt` as an optimistic
concurrency check. Each successful request atomically updates the employee and appends an audit
row with the actor subject, changed field names, reason, and request ID. The audit omits old/new
field values. The first phase intentionally does not add hard-delete or arbitrary override APIs.

## API behavior

- `GET /api/v1/employees/me`: the linked profile.
- `GET /api/v1/employees`: own profile for employees; manager plus reporting subtree for managers.
- `GET /api/v1/employees/{id}`: own profile or a report in the manager's subtree.
- `GET /api/v1/admin/employees`: platform-admin employee search and listing.
- `POST /api/v1/admin/employees`: platform-admin employee creation with a reason; the only way to create the first employee.
- `GET /api/v1/admin/employees/{id}`: platform-admin record read.
- `PUT /api/v1/admin/employees/{id}`: platform-admin validated correction with a reason and `expectedUpdatedAt`.
- `GET /api/v1/admin/employees/{id}/audit`: paginated correction audit history.
- `GET` and `POST /api/v1/admin/locations`, `PUT` and `DELETE /api/v1/admin/locations/{id}`: platform-admin location management.
- `GET` and `PUT /api/v1/admin/employees/{id}/base-locations`: platform-admin base location history, with a reason.
- `GET` and `POST /api/v1/admin/holidays`, `PUT` and `DELETE /api/v1/admin/holidays/{id}`: platform-admin holiday management.
- `POST /api/v1/admin/holidays/import`: platform-admin import of one year's holidays.
- `GET` and `POST /api/v1/admin/work-tags`, `PUT` and `DELETE /api/v1/admin/work-tags/{id}`: platform-admin work-tag management.
- `POST /api/v1/admin/work-tags/import`: platform-admin import of several work tags.
- Employee-scoped time, leave, and expense collections: own ID only.
- Global time/expense lists and summaries: restricted to the caller; managers must request a specific in-tree employee.
- Time/leave/expense `PUT` and `DELETE`: ownership checked before the controller.
- Management writes, unknown paths, and cross-user requests: `403 forbidden`.
- Missing trusted credentials or subject: `401 unauthorized`.

Responses containing employee data use `Cache-Control: no-store`. The UI maintains
a separate in-memory query cache per authenticated subject and removes the workspace
when the session expires or the user signs out. Session checks run on window focus
and periodically; any API 401 also clears the displayed session.

## Review and verification

Mock mode signs in as Asha Rao (E-1001) and enforces the same ownership restrictions
in the test mock handler. Other fixture users remain for isolation tests. Reloading
mock mode resets the fixture state. Real authorization always runs in the BFF/EMS;
mock restrictions are for UI development only.

Automated checks cover cross-user profile reads, queries, summaries, mutations,
unlinked users, missing/forged service credentials, spoofed identity headers,
gateway session/CSRF requirements, and mock identity switching. A deployment should
also be exercised with two real Keycloak users linked to separate employee records;
the local unit tests do not replace that end-to-end check.
