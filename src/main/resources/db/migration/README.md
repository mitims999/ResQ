# Database migrations

Flyway scans this directory at application startup. There are intentionally no SQL migrations yet: this milestone configures connectivity only and introduces no job schema.

Future migrations use names such as `V1__create_jobs_and_attempts.sql`, after the schema is approved. Flyway records applied migrations in `flyway_schema_history`. Do not edit a migration after it has been applied; add a new version instead.

Hibernate validates mapped entities (`ddl-auto: validate`) and does not create or update the schema. Flyway clean is disabled. An initial warning about no migrations found is expected until the first SQL migration is introduced.

## Current target (7 November 2026)

Java 25 / Spring Boot 4.1.2 with Supabase Free hosted PostgreSQL. No Docker, WSL, Linux, or local PostgreSQL in current development. Supabase connectivity, TLS/trust, credentials, migration privileges, and isolated hosted database tests await an approved batch; none has been verified. The original Docker/Testcontainers suite is legacy reference only. Never point destructive test cleanup at shared data.
