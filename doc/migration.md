# Employee service cutover runbook

The employee service is now the Spring Boot/JDBC implementation in the
`employee-management-service` project. The former Go implementation has been removed
from the workspace. The Java service uses the same employee PostgreSQL schema and API
contract.

## Validation sequence

1. Take a PostgreSQL backup from the Go service environment.
2. Restore the backup into a validation database or isolated PostgreSQL instance.
3. Point `EMPLOYEE_DATABASE_URL` or the `EMPLOYEE_DB_*` variables at that validation database.
4. Start the Java service. Flyway will baseline an existing schema at version `6`, then
   apply `V7__create_monthly_time_entry_documents.sql` and backfill monthly JSON documents
   from the legacy `time_entries` table.
5. Run employee, identity-link, time-entry, expense, filter, summary, and delete-blocking
   smoke tests against the Java implementation.
6. Compare response payloads with the contract at
   `../specs/api-contract.yaml`.

## Cutover

1. Stop writes to the Go employee service or place it in maintenance mode.
2. Take a final database backup.
3. Start the Java service against the same database.
4. Verify `/healthz`, employee listing, time-entry summary, expense summary, and the
   internal API key check.
5. Point the BFF/UI proxy to the Java service.

## Rollback

Stop the Java container and restore the previous application release from your release
artifacts. Do not roll back the database unless a Java migration has changed the schema;
the initial Java migration set is compatible with the existing six-migration schema.

The Java implementation deliberately does not connect to Keycloak or any other service
database. Identity linking stores only the identity provider's user ID. The legacy
`time_entries` table remains during this first monthly-document rollout so the migration
can be verified and rolled back safely.
