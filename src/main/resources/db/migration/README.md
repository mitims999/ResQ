# Database migrations

Flyway scans this directory at application startup. There are intentionally no SQL migrations yet: this milestone configures connectivity only and introduces no job schema.

Future migrations use names such as `V1__create_jobs_and_attempts.sql`, after the schema is approved. Flyway records applied migrations in `flyway_schema_history`. Do not edit a migration after it has been applied; add a new version instead.

Hibernate validates mapped entities (`ddl-auto: validate`) and does not create or update the schema. Flyway clean is disabled. An initial warning about no migrations found is expected until the first SQL migration is introduced.

## Current target (7 November 2026)

Java 25 / Spring Boot 4.1.2 with Supabase Free hosted PostgreSQL. No Docker, WSL, Linux, or local PostgreSQL in current development. Supabase connectivity, TLS/trust, credentials, migration privileges, and isolated hosted database tests await an approved batch; none has been verified. The original Docker/Testcontainers suite is legacy reference only. Never point destructive test cleanup at shared data.

## Versions (Member 1 allocates numbers)

| Version | File | Status |
|---|---|---|
| V1 | `V1__create_jobs_and_attempts.sql` | IMPLEMENTED, never executed against a database (28 December 2026) |

This supersedes the statements above that no SQL migration exists. Ask for the next number before adding one.

## Running the live persistence test (project owner, or with explicit authorization)

1. Review V1. It cannot be edited once applied.
2. Run `docs/database/provision-roles.sql`, then set a password for each role yourself. Keep `resq` and `resq_it` out of the Data API's exposed schemas.
3. In a private terminal set the five `RESQ_IT_*` variables listed in `.env.example`. The URL ends with `?sslmode=verify-full`.
4. Run `mvn -Dtest=JobPersistenceIT test`. It migrates `resq_it`, then writes and deletes rows there.
5. Report pass/fail counts and failing test names only. Raw output can contain the database host.
