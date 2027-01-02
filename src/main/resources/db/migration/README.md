# Database migrations

Flyway scans this directory at application startup. V1 defines the jobs and job_attempts schema. It is IMPLEMENTED but has not been verified against PostgreSQL; publishing the SQL does not execute it.

Migrations use versioned names such as `V1__create_jobs_and_attempts.sql`. Flyway records applied migrations in `flyway_schema_history`. Do not edit a migration after it has been applied; add a new version instead.

Hibernate validates mapped entities (`ddl-auto: validate`) and does not create or update the schema. Flyway clean is disabled. Normal startup can apply V1, so run it only with explicit database authorization after reviewing schema, role and isolation requirements.

## Current target

Neon PostgreSQL Free over verified TLS, Java 25 / Spring Boot 4.1.2. Flyway logs in as its own schema-owner role. Migration execution, JPA mappings, role privileges and hosted persistence tests are unverified: no Neon project exists yet. Never point destructive test cleanup at shared data.

## Versions (Member 1 allocates numbers)

| Version | File | Status |
|---|---|---|
| V1 | `V1__create_jobs_and_attempts.sql` | IMPLEMENTED, never executed against a database (28 December 2026) |

V1 was published in commit 85306da on 29 December. Ask Member 1 for the next number before adding a migration. The earlier connectivity-only description was superseded by Batch 1; no live migration execution has been reported.

## Running the live persistence test (project owner, or with explicit authorization)

Follow [the Neon setup and verification steps](../../../../../docs/database/provider-verification-checklist.md).
