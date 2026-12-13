# 0020: Separate Bank runtime and migration database roles

- **Status:** Accepted
- **Date:** 2026-12-10
- **Author:** student 2
- **Affects:** Bank backend, PostgreSQL deployment, audit and account deposits

## Context

The Bank backend currently connects as the PostgreSQL superuser in the local Compose profile. That gives normal request handling schema-changing privileges, and database table grants do not protect audit or account-deposit history from accidental application updates/deletes. The Bank must keep audit events append-only; least privilege is additional hardening.

## Decision

- The Bank runtime connects as `bank_runtime`; Flyway connects separately as `bank_migrator`. Runtime has no superuser, role/database creation or schema DDL privileges.
- The migration role owns Flyway-managed objects and has schema creation rights. A repeatable Compose bootstrap provisions both roles and their table/sequence grants without resetting existing database data.
- `bank_runtime` may append and read `audit_event` and `account_deposit`, but cannot update or delete those rows. PostgreSQL triggers provide a second enforcement layer. These PostgreSQL-only protections live under `db/migration-postgresql`, activated by the `postgresql` Spring profile; H2 tests continue to use common migrations.
- Local Compose passwords are development defaults only and are overrideable with environment variables; production deployments must provision independent strong credentials.

## Alternatives considered

- Keep `postgres` for application and Flyway: rejected because the application would retain superuser/DDL authority at runtime.
- Rely only on JPA `updatable = false` and code conventions: rejected because they do not prevent direct SQL updates or deletes.
- Use PostgreSQL triggers alone: rejected because explicit privilege revocation makes the runtime role's intended permissions reviewable and least-privilege.

## Consequences

Compose and host development need to provision the roles before backend startup. Existing Bank volumes are retained; bootstrap transfers ownership of current public-schema objects to the migration role and reapplies runtime grants. Database hardening verification is available through `bank/backend/scripts/verify-db-hardening.sql`.