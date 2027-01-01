# PostgreSQL provider verification handoff

Status: PLANNED. The owner is evaluating hosting because of the existing provider's inactivity policy. No replacement is selected or provisioned here; this document does not verify the reported policy or change hosting. Standard PostgreSQL/JPA/Flyway architecture and the seven-phase order remain.

## Before any live operation

1. Approve provider choice, costs, isolated database/schema, role identities, migration scope and cleanup. Never reuse shared production data as test fixtures.
2. Confirm existing V1 application history privately before editing any migration. No SQL/schema/role changes were made in the offline batch.
3. Owner configures protected inputs privately. Do not read private .env/credential/certificate files or share hostnames, identities, URLs, raw errors or stack traces.
4. Review provider connection mode, PostgreSQL version, supported login roles, connection budgets and service limits. Existing URL policy still requires port 5432 and normal startup's exact `?sslmode=verify-full`; a different provider's requirements need explicit review, not a weakened workaround.

## Connectivity, TLS and privileges

- Verify server certificate trust and hostname with verify-full for every connection path: runtime Hikari, separate Flyway datasource, test role checks and cleanup. The old successful Supabase SELECT 1 does not verify another provider.
- Review trust-source and safe timeout/error-output behavior for Flyway/direct JDBC paths; Hikari's factory, connect/socket timeouts and error-detail property do not automatically govern them.
- Verify separate runtime/migration/test roles and effective PUBLIC/inherited privileges. Runtime should read/insert/update and use the attempt sequence, not delete or alter schema. Check actual positive/negative operations rather than GRANT text alone.
- Existing provisioning SQL is owner-reviewed one-time SQL and contains no passwords. Do not execute it automatically or assume its provider privileges are portable.

## Persistence and APIs

- Apply reviewed V1 only under authorized isolation; validate Flyway history and Hibernate types, especially JSONB, Instant/TIMESTAMPTZ, strings/enums and native `{h-schema}` expansion.
- Exercise insertIfAbsent, findById, keyed lookup, pagination and status filtering against real PostgreSQL. Measure query plans later with realistic data.
- Verify positive runtime INSERT/UPDATE and expected rejection SQLStates: CHECK 23514, FK 23503, uniqueness 23505, denied DELETE 42501. These assertions exist in the revised live fixture but have not run.
- Verify rollback, begin/query/commit failures, commit-before-202, and unknown-commit retry using the same key. Test key conflicts, equivalent requests, omitted keys, simultaneous duplicates and a competing transaction that rolls back.
- Submit via HTTP, stop the process, restart and retrieve the same durable job. Mocks do not establish this.

## Test execution and cleanup

`mvn -o verify` is the offline default: tags `postgresql` and `legacy-docker` are excluded. Live test class discovery also requires explicit `-Dtest=JobPersistenceIT`; there is no automatic Failsafe lifecycle or live profile.

Only after authorization, the owner may run the existing toolchain command:

```text
mvn -Dtest=JobPersistenceIT -Dresq.test.excludedGroups=legacy-docker -Dresq.live-tests.authorized=true test
```

The property is an execution acknowledgment, not permission from the user. Without it the live class is disabled; disabled/excluded classes are not passing integration evidence. Keep the Docker legacy tag excluded. Do not execute broad selections with exclusions cleared.

The live fixture checks both connected test role identities, pins the Flyway URL to the checked test URL, uses random key prefixes and generated job IDs, and cleans up only those IDs. Invalid UPDATE/DELETE tests target their own rows. Schema and Flyway history are intentionally retained; cleanup is not a DROP or Flyway clean. Review this compiled but unexecuted fixture before authorizing it. Failed cleanup and external termination can leave test rows: agree recovery limited to that test run's owned IDs. Do not remove other developers' rows.

## Engine verification after Phase 1

- Atomic capacity-aware claiming and attempt insertion/increments; two workers, rollback, dispatch rejection and connection loss.
- SQL predicates must atomically check job ID, PROCESSING state, owner, claim version and database-time expiry. ClaimLease is advisory in Java and cannot lock or fence concurrent writers.
- Lease renewal, exact-boundary expiry, stale completion/renewal, recovery/completion races, attempt abandonment and retry exhaustion.
- JPA persistence-context staleness after native updates, database clock comparisons, transaction timeouts, executor rejection/shutdown, hung handlers and execution deadlines.
- Crash/restart with pending/processing/retry work; bounded connection/worker utilization; sanitized errors and no duplicate external-effect claims.

None of these database behaviors was verified in the offline batch. Provider selection and live execution remain separate approvals, not technical blockers for the completed offline work.
