# Database migrations

Flyway scans this directory at application startup. V1 defines the jobs and job_attempts schema. It is IMPLEMENTED but has not been verified against PostgreSQL; publishing the SQL does not execute it.

Migrations use versioned names such as `V1__create_jobs_and_attempts.sql`. Flyway records applied migrations in `flyway_schema_history`. Do not edit a migration after it has been applied; add a new version instead.

Hibernate validates mapped entities (`ddl-auto: validate`) and does not create or update the schema. Flyway clean is disabled. Normal startup can apply V1, so run it only with explicit database authorization after reviewing schema, role and isolation requirements.

## Current target (30 December 2026)

Java 25 / Spring Boot 4.1.2 with Supabase Free hosted PostgreSQL. No Docker, WSL, Linux, or local PostgreSQL in current development. Basic JDBC authentication/TLS/SELECT 1 was manually verified by the user on 7 November. Migration execution, JPA mappings, role privileges and isolated hosted persistence tests remain unverified. The original Docker/Testcontainers suite is legacy reference only. Never point destructive test cleanup at shared data.

## Versions (Member 1 allocates numbers)

| Version | File | Status |
|---|---|---|
| V1 | `V1__create_jobs_and_attempts.sql` | IMPLEMENTED, never executed against a database (28 December 2026) |

V1 was published in commit 85306da on 29 December. Ask Member 1 for the next number before adding a migration. The earlier connectivity-only description was superseded by Batch 1; no live migration execution has been reported.

## Running the live persistence test (project owner, or with explicit authorization)

1. Review V1. It cannot be edited once applied.
2. Run `docs/database/provision-roles.sql`, then set a password for each role yourself. Keep `resq` and `resq_it` out of the Data API's exposed schemas.
3. In a private terminal set the five `RESQ_IT_*` variables listed in `.env.example`. The URL ends with `?sslmode=verify-full`.
4. Run `mvn -Dtest=JobPersistenceIT test`. It migrates `resq_it`, then writes and deletes rows there.
5. Report pass/fail counts and failing test names only. Raw output can contain the database host.
