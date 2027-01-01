# ResQ — Reliable Background Job Processing for Java Applications

> **Document:** Updated technical specification, engineering roadmap, and product strategy
> **Updated:** 30 December 2026 (offline progress; seven-phase order retained)
> **Project type:** Java backend engineering / reliability / developer infrastructure
> **Primary stack:** Java 25, Spring Boot 4.1.2, Maven, Supabase Free hosted PostgreSQL, JPA/Hibernate, Flyway
> **Planned integrations/presentation/deployment:** Razorpay Test Mode, email delivery, React + TypeScript dashboard, Google Cloud deployment, Google Cloud Workflows (final phase); Kafka remains optional/off the active roadmap
> **Current status:** **IN PROGRESS, not a verified functional MVP.** Persistence foundations and production submit/get/list service/controller code exist. Offline policy, service, MockMvc, execution/capacity/lease checks pass; real PostgreSQL migrations, transaction behavior, durability and end-to-end execution remain unverified. No production scheduling/claiming/recovery is enabled. Hosting is under evaluation by the owner; no replacement has been selected. See CODEX.md and docs/reports/2026-12-30-offline-development.md for scoped evidence.
> **Approach:** Build the reliable database-backed engine first; validate software usability second; add distributed messaging only when necessary.

---

## 1. Executive summary

**ResQ** is a lightweight, self-hostable background-job processing service for Java applications. Applications submit predefined jobs via a REST API; ResQ persists job state in PostgreSQL, processes eligible work asynchronously, retries transient failures with bounded backoff, records every attempt, and isolates exhausted jobs for inspection and controlled reprocessing.

**One-line pitch:** ResQ helps Java backend applications reliably run background jobs while making failures easier to diagnose, reproduce, and recover from.

**Two objectives:**

1. **Engineering/portfolio:** Demonstrate solid Java, Spring Boot, SQL, transactions, concurrency, idempotency, failure recovery, testing, observability, and measured performance.
2. **Potential software product:** Package ResQ so another developer can install it, submit supported jobs, inspect problems, and recover failed work with minimal help.

**Critical reality:** This is an established software category. Tools such as JobRunr and Temporal already solve overlapping problems. A well-executed ResQ is a valuable engineering project; a viable product requires a *tested*, meaningful advantage for a specific developer audience. Do not advertise ResQ as a new category of software or imply that retries alone provide universal self-healing.

### Intended positioning (hypothesis, not proven)

> A lightweight, self-hosted job-processing service for small Java applications, especially useful when developers need transparent failure timelines, safe retry controls, crash-recovery visibility, and an approachable operational setup.

We will **validate** that positioning with real developers rather than assume it is differentiated.

### Illustrative use cases

- Generate reports or CSV exports without blocking HTTP requests.
- Resize images or process uploaded documents.
- Run simulated email notifications or third-party integrations.
- Execute periodic maintenance or data-import tasks (later, if scheduled jobs are implemented).

**MVP scope:** Simulated, predefined job handlers. No arbitrary code execution, user-uploaded executable scripts, or external dependency integrations in the first build.

---

## 2. Honest project assessment and success criteria

### Assessment of the idea (not completed implementation)

| Dimension | Initial assessment | Reason |
|---|---:|---|
| Overall project idea | **7.5/10** | Strong practical engineering scope; established competitive category |
| Backend learning value | **9/10** | Excellent opportunity to learn concurrency, persistence, reliability and testing |
| Resume potential **if executed well** | **8.5/10** | Stronger than ordinary CRUD if behavior is demonstrably correct |
| Technical real-world usefulness | **8/10** | The underlying problem is common, but ResQ must prove reliability |
| Originality of concept | **4/10** | Existing tools already handle durable background jobs |
| Commercial potential **as currently specified** | **4.5/10** | Differentiation, distribution, and willingness to pay are unproven |

These are **subjective planning judgments**, not industry benchmarks or predictions of hiring or business success. An incomplete implementation does not automatically earn the resume rating.

### What success looks like

**Engineering success:** A repeatable demo and automated tests show that work persists across restarts, workers do not double-claim a job in the same claim epoch, transient errors are retried, exhausted jobs remain inspectable, stale worker updates cannot overwrite newer state, and measured results are honestly reported.

**Usability success:** An independent developer can configure the documented Java 25 + Supabase Free setup, submit a supported job, inspect its status and attempts, and recover a failed job without direct assistance.

**Product validation success:** Developers independently identify a meaningful reason to use ResQ instead of an existing tool. Actual repeated use matters more than compliments or a visually attractive dashboard.

---

## 3. Problem statement, goals and boundaries

A web request should not remain blocked while a long-running job executes. Moving work to the background improves responsiveness but introduces new failure modes:

- Dependency timeouts and temporary outages.
- Process restarts while tasks wait or run.
- Duplicate submissions or duplicate deliveries.
- Multiple workers competing for the same job.
- Workers hanging, disappearing, or outliving their claims.
- Repeated failures filling capacity.
- Difficult diagnosis of what happened, when, and why.

### MVP goals

1. Accept job submissions through versioned REST endpoints.
2. Validate supported job type and payload.
3. Persist jobs, timestamps and execution attempts in PostgreSQL.
4. Return `202 Accepted` without blocking on execution.
5. Run jobs through a bounded asynchronous worker mechanism.
6. Distinguish transient from permanent failures.
7. Retry transient failures up to a configurable attempt limit.
8. Mark exhausted or permanently failed work as `DEAD`.
9. Support idempotent submission requests.
10. Support safe status inspection and controlled manual requeue.
11. Test failure and restart scenarios against real PostgreSQL.
12. Report measured throughput, latency and recovery behavior.

### Out of scope for the first MVP

- General workflow orchestration / DAG engine.
- Executing arbitrary user-provided programs from request payloads.
- Exactly-once execution of arbitrary side effects.
- Complex multi-tenant hosted SaaS.
- Kubernetes, service mesh, large microservice architecture.
- Kafka, Redis, multiple queue backends, advanced priorities, recurring jobs.
- Production-grade public deployment without authentication, operations controls and security work.

**Architectural rule:** Build a **modular monolith** and database-backed job engine first. Introduce complexity only when benchmarks, reliability requirements, or developer feedback justify it.

---

## 4. Technology stack and rationale

This approved stack and Section 10 replace the 3 November Java 21/local-Docker plan. Historical choices and roadmap are retained in Section 22; implementation history remains in CODEX.md.

| Area | Current choice | Purpose / introduction |
|---|---|---|
| Java/build/framework | Java 25, Maven, Spring Boot 4.1.2 | Current compiler target/runtime; retain Boot-managed versions |
| HTTP/validation | Spring Web MVC, Jakarta Validation, Jackson 3 | Existing API contracts/error handling; durable endpoints in Phase 1 |
| Database | Supabase Free hosted PostgreSQL | Session Pooler JDBC/TLS manually verified; Phase 1 durable storage remains planned |
| Persistence | Spring Data JPA / Hibernate; native SQL claims | Phase 1 CRUD/transactions; Phase 2 queue locking |
| Schema | Flyway + PostgreSQL module | V1 jobs/attempts SQL exists; live execution unverified |
| Execution/reliability | Spring Scheduling + bounded Java executors, PostgreSQL transactions/leases/fencing | Phase 2; PostgreSQL remains the job-state authority |
| Tests | Boot-managed JUnit 6, Mockito, Spring Boot Test/MockMvc; isolated real hosted-PostgreSQL tests planned | Current pure/MVC tests pass; legacy Testcontainers suite retained inactive, not required by this setup |
| Operations | Actuator, Micrometer | Health foundation exists; engine metrics/recovery evidence in Phase 2 |
| Payments | Razorpay Test Mode only | Phase 3 verified webhooks and durable event deduplication |
| Email | Actual email delivery integration; provider undecided | Phase 4 confirmation jobs with safe retry/idempotency |
| Presentation | React + TypeScript dashboard | Phase 5 monitoring after reliable backend |
| Deployment | Google Cloud; service selection/cost review pending | Phase 6 secrets, HTTPS, operational monitoring |
| Orchestration | Google Cloud Workflows | Final Phase 7 cross-service workflow; not ResQ job retry ownership |
| API tooling | curl/Postman; OpenAPI optional | Debugging/examples; no promise of job acceptance before database commit |

**Environment:** Native Windows Java/Maven development with Supabase Free. No Docker, WSL, Linux, or local PostgreSQL is used for the current setup. compose.yaml and Docker-dependent tests/dependencies are legacy references, not current prerequisites; do not run them in this batch. No replacement database is authorized.

**Compatibility:** Official Boot 4.1.2 requirements include Java 25. The 7 November clean compile/test verifies the exercised dependencies with release 25 bytecode; remote database and external-service behavior still need separate integration evidence. Keep Boot-managed dependencies rather than arbitrary overrides. The earlier JUnit 5 wording is superseded by the user-approved managed JUnit 6 stack.

**Security/cost:** Never commit credentials or a database URL containing credentials. Supply DB_URL, DB_USERNAME, DB_PASSWORD separately through protected process/IDE settings; verify TLS trust and a suitable Supabase connection mode in Phase 1. Choose Free explicitly; review current quotas/limits and all other provider costs before enabling resources. No quota, availability, or universal-free claim is made.

**Avoid:** Redis, Kubernetes, premature Kafka/microservices, real payments, early dashboard/cloud deployment, and overlapping retry systems.

---

## 5. Overall system architecture

### 5.1 Database-backed version (first build)

```mermaid
flowchart TB
    Client[Client / curl / Postman] --> API[Spring Boot REST API]
    API --> Service[Job Service + Validation]
    Service --> DB[(PostgreSQL: jobs + attempts)]
    API --> Status[Status / Attempts / Retry APIs]
    Status --> DB
    Scheduler[Scheduled Poller] --> DB
    DB --> Claim[Transactional Job Claim]
    Claim --> Pool[Bounded Worker Executor]
    Pool --> Handler[Registered Job Handler]
    Handler --> Outcome[Success / Transient / Permanent Failure]
    Outcome --> DB
    Dashboard[Optional Dashboard] -.-> API
```

**Responsibilities:**

- **REST controller:** HTTP validation, DTOs, response codes; never runs long work inline.
- **Job service:** Accepts a supported job, handles idempotency, persists state.
- **PostgreSQL:** Source of truth for job state, retries, leases and attempt history.
- **Scheduler:** Periodically locates eligible work.
- **Claim repository:** Claims rows atomically; handles concurrency semantics.
- **Bounded executor:** Processes no more than configured concurrent jobs.
- **Job handler registry:** Maps a known `job_type` to a safe application-defined implementation.
- **Retry policy:** Computes classification, next run time and attempt exhaustion.
- **Recovery component:** Detects expired leases and safely transitions abandoned jobs.
- **Inspection API:** Lists status and attempts; controls restricted manual retries.

### 5.2 Important execution-boundary decision

ResQ begins as a **service** with **registered, known job handlers** that execute inside its worker process. A client can submit a *supported job type plus data*; a REST request does **not** cause the service to execute arbitrary Java methods in another application's address space.

For eventual product adoption, decide between:

1. **Standalone service + worker adapter/SDK:** Other applications explicitly register or deploy their own worker implementations. More operational flexibility, but a more complex integration model.
2. **Embedded Java library:** Jobs execute in the host application's process (closer to JobRunr). Easier application integration, but differs from the proposed service architecture.

**Default now:** Standalone service for learning; revisit the integration model after actual developer feedback. Do not promise plug-and-play execution of arbitrary business code before this is designed.

### 5.3 Integration and orchestration boundaries (PLANNED)

Supabase hosts PostgreSQL; ResQ remains the Java service and job-state authority. Razorpay Test Mode webhook -> signature verification and durable deduplication -> confirmation job -> ResQ worker -> email provider. The dashboard inspects ResQ APIs after reliability is proven; Google Cloud deployment follows in Phase 6.

In final Phase 7, Google Cloud Workflows coordinates services and follows durable job IDs/results. ResQ owns individual execution/retries/failure recovery. A workflow retry must not independently repeat an email/payment-confirmation action already managed by ResQ. Duplicate webhooks, uncertain provider outcomes, and lost HTTP responses still need durable idempotency and explicit retry budgets. No integration is implemented by these diagrams/descriptions.

### 5.4 Request-to-execution flow

```mermaid
flowchart TD
    A[Client submits supported job] --> B[Validate payload and idempotency key]
    B -->|Invalid| C[Return 400 / 409 as appropriate]
    B -->|Valid| D[Commit job to PostgreSQL]
    D --> E[Return 202 + job ID]
    D --> F[Poller finds eligible job]
    F --> G[Atomically claim with lease + claim version]
    G --> H[Worker executes registered handler]
    H --> I{Outcome?}
    I -->|Success| J[Mark COMPLETED if claim still owned]
    I -->|Transient failure| K{Attempts remain?}
    K -->|Yes| L[Record failure; schedule RETRY_WAIT]
    L --> F
    K -->|No| M[Mark DEAD]
    I -->|Permanent failure| M
    H -. Worker crash / timeout .-> N[Lease expires; recovery examines job]
    N --> O[Record abandonment; retry or DEAD]
    O --> F
```

**Correctness principle:** A job must be saved **before** the API reports acceptance. An in-memory queue or `@Async` alone is not a durable job queue.

---

## 6. Job lifecycle and failure semantics

### 6.1 Job statuses

| Status | Meaning |
|---|---|
| `PENDING` | Accepted; eligible for its first run |
| `PROCESSING` | A worker currently holds a processing claim/lease |
| `RETRY_WAIT` | A retry is scheduled for `next_run_at` |
| `COMPLETED` | Handler reported successful completion and current claim updated state |
| `DEAD` | Permanent failure or maximum attempts exhausted; requires review/manual requeue |

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING: worker claims
    RETRY_WAIT --> PROCESSING: eligible worker claims
    PROCESSING --> COMPLETED: success
    PROCESSING --> RETRY_WAIT: transient failure / recovered abandoned lease
    PROCESSING --> DEAD: permanent failure / attempts exhausted
    DEAD --> PENDING: authorized manual requeue
```

**Status semantics:** `COMPLETED` records ResQ's outcome for its handler. It does not prove that an external non-transactional side effect happened *exactly once*.

### 6.2 Retry policy

- `max_attempts` **includes the first run**. Development example: 3 total attempts.
- Attempt 1: run immediately.
- Failure after attempt 1: retry after approximately 1 second.
- Failure after attempt 2: retry after approximately 2 seconds.
- Failure after attempt 3: transition to `DEAD`.
- Use exponential backoff with configurable base, maximum delay, and optional bounded jitter.
- Retry transient failures (timeouts, temporary dependency outages). Do not reflexively retry permanent errors (invalid payload, unsupported job type, incompatible data).
- Manual requeue must have a clear policy for resetting attempts, preserving history, recording actor/reason, and limiting repeat abuse.

### 6.3 Crash recovery and leases — mandatory for a strong engineering project

A worker may crash while a job remains `PROCESSING`. A row lock cannot be held throughout arbitrary long-running business execution; therefore job claims need **durable leases**.

**Proposed approach:**

1. Atomically select an eligible row and set `status=PROCESSING`, `lease_owner`, `lease_expires_at`, and an incremented `claim_version` (or unique `claim_token`).
2. Commit that short database transaction **before** doing the expensive work.
3. The active worker periodically renews its lease while it is still healthy and owns the current claim.
4. On completion or failure, update state only if that job is still `PROCESSING` **and** the ownership/version still matches.
5. A recovery scanner finds expired `PROCESSING` leases, records the abandoned attempt and makes work retryable or `DEAD` based on the attempt budget.

**Safety qualification:** Lease expiry can cause re-execution if an old worker is merely slow rather than dead. Claim fencing protects **ResQ's database state**, but cannot by itself undo or prevent an external API side effect. Handlers interacting with external services must be idempotent or use provider-supported idempotency mechanisms.

### 6.4 Concurrency-safe claiming

For multiple consumers, use a short transaction with a query of the following *illustrative* form:

```sql
-- Pseudocode-shaped SQL: adapt to your migrations and transaction approach.
SELECT id
FROM jobs
WHERE status IN ('PENDING', 'RETRY_WAIT')
  AND next_run_at <= CURRENT_TIMESTAMP
ORDER BY next_run_at, created_at
LIMIT :batch_size
FOR UPDATE SKIP LOCKED;
-- Update claimed rows to PROCESSING with lease + version, then COMMIT.
```

Do not keep the lock open while running a job. Verify atomicity and ordering using integration tests with two concurrent workers. PostgreSQL explicitly identifies `SKIP LOCKED` as useful for queue-like access, while noting it provides an inconsistent view unsuitable for general-purpose queries: [PostgreSQL locking documentation](https://www.postgresql.org/docs/current/sql-select.html).

### 6.5 Submission idempotency versus execution idempotency

These are **different problems**:

- **Submission idempotency:** When the same idempotency key + same request is submitted again, return the prior job or a documented equivalent result. A reused key with *different* request content should produce a conflict.
- **Execution idempotency:** A job may run more than once due to crashes, retries or delivery. To avoid duplicate emails/charges/updates, the actual handler must safely detect repeated effects; an API idempotency key alone is insufficient.

Use a database uniqueness constraint for submission keys and store a request fingerprint. Ensure that concurrent submissions with the same key behave deterministically. If a multi-tenant version is ever implemented, scope the constraint to the tenant.

---

## 7. Data model and migrations

### 7.1 `jobs`

| Column | Type | Purpose |
|---|---|---|
| `id` | UUID PK | Unique job identifier |
| `job_type` | VARCHAR | Registered handler type |
| `payload` | JSONB | Validated input; must not contain unprotected secrets |
| `status` | VARCHAR | Current lifecycle status |
| `attempt_count` | INTEGER | Retry-budget attempts started, including abandoned claims |
| `lifetime_attempts` | INTEGER | Never-reset attempt sequence; approved addition in Member 1 Batch 1 |
| `max_attempts` | INTEGER | Maximum total starts, counting the first execution |
| `next_run_at` | TIMESTAMPTZ | Earliest eligible claim time |
| `idempotency_key` | VARCHAR NULL | Request deduplication key |
| `request_fingerprint` | VARCHAR NULL | Detect conflicting use of the same key |
| `last_error` | TEXT NULL | Sanitized latest failure summary |
| `lease_owner` | VARCHAR NULL | Worker identity for active claim |
| `lease_expires_at` | TIMESTAMPTZ NULL | Claim expiry |
| `claim_version` | BIGINT | Monotonic claim generation for fenced state updates |
| `created_at` | TIMESTAMPTZ | Submission time |
| `updated_at` | TIMESTAMPTZ | Last state transition |
| `completed_at` | TIMESTAMPTZ NULL | Completion time |

**Recommended constraints/indexes:**

- Primary key on `id`.
- Unique index on non-null `idempotency_key` for single-tenant version.
- `CHECK (attempt_count >= 0 AND max_attempts >= 1)`.
- Index `(status, next_run_at)` for eligible polling.
- Index `(status, lease_expires_at)` for expired-lease scanning.
- Foreign keys from attempt records; relevant indexes on `job_id`.
- Use Java enums and DTO validation, plus database constraints for important invariants.

### 7.2 `job_attempts`

| Column | Type | Purpose |
|---|---|---|
| `id` | BIGSERIAL PK | Attempt record ID |
| `job_id` | UUID FK | Parent job |
| `attempt_number` | INTEGER | Monotonically increasing attempt sequence |
| `claim_version` | BIGINT | Claim generation for audit and fencing |
| `worker_id` | VARCHAR NULL | Processing worker identifier |
| `started_at` | TIMESTAMPTZ | Start time |
| `finished_at` | TIMESTAMPTZ NULL | Finish time |
| `outcome` | VARCHAR | `SUCCESS`, `FAILURE`, `ABANDONED` (and consistent terminal policy) |
| `error_message` | TEXT NULL | Sanitized failure detail |
| `duration_ms` | BIGINT NULL | Execution duration |

Consider `UNIQUE (job_id, attempt_number)` and indexes on `job_id` and start time. Decide whether an abandoned attempt is closed by a recovery scanner or worker coordinator and test race conditions.

### 7.3 Later database tables

- `outbox_events` for Kafka transactional outbox (event ID, job ID, type, payload, creation/publication status).
- `audit_events` for administrative retries or operator actions.
- `tenants`, `api_keys`, `users` **only if** product requirements justify multi-tenancy.

Use **Flyway** migrations. Never rely on auto-generated schema changes as the release migration strategy.

---

## 8. REST API contract

Base path: `/api/v1`.

| Method | Endpoint | Purpose | Target phase |
|---|---|---|---|
| `POST` | `/jobs` | Submit new supported job | Foundation |
| `GET` | `/jobs/{id}` | Retrieve status and details | Foundation |
| `GET` | `/jobs` | Paginated list, status filter | Foundation |
| `GET` | `/jobs/{id}/attempts` | Attempt history | Engine/reliability |
| `POST` | `/jobs/{id}/retry` | Authorized manual requeue of `DEAD` job | Reliability |
| `POST` | `/jobs/bulk` | Optional batch submission | Later |
| `GET` | `/actuator/health` | Restricted application health endpoint | Testing |

### Example submit request

```http
POST /api/v1/jobs HTTP/1.1
Content-Type: application/json
Idempotency-Key: report-2026-001
```

```json
{
  "jobType": "GENERATE_REPORT",
  "payload": {
    "reportName": "monthly-sales",
    "format": "CSV",
    "simulateFailure": "TRANSIENT"
  }
}
```

### Example accepted response

```http
HTTP/1.1 202 Accepted
Content-Type: application/json
```

```json
{
  "id": "6a7f6b24-6f72-4b9c-9a10-7a8f4a65b21a",
  "status": "PENDING",
  "createdAt": "2026-10-16T10:00:00Z"
}
```

### Example status response

```json
{
  "id": "6a7f6b24-6f72-4b9c-9a10-7a8f4a65b21a",
  "jobType": "GENERATE_REPORT",
  "status": "RETRY_WAIT",
  "attemptCount": 1,
  "maxAttempts": 3,
  "nextRunAt": "2026-10-16T10:00:01Z",
  "lastError": "Simulated temporary dependency failure"
}
```

**HTTP behavior:**

- `202`: Valid asynchronous job accepted.
- `400`: Invalid fields or unsupported job type (some teams prefer `422`; choose and document a consistent contract).
- `404`: Unknown job ID.
- `409`: Reused idempotency key with differing request fingerprint or invalid state transition.
- `401` / `403`: Add appropriately when authentication/authorization is introduced.

Avoid exposing stack traces, connection strings, credentials, raw private payloads, or internal sensitive exception details. Use consistent JSON errors and ISO-8601 timestamps.

---

## 9. Suggested package and repository structure

```text
resq/
├── pom.xml
├── README.md
├── Dockerfile                # Historical suggestion; no current file/service selected
├── compose.yaml              # Legacy reference; not current setup
├── .env.example
├── docs/
│   ├── architecture.md
│   ├── job-lifecycle.md
│   ├── failure-model.md
│   ├── benchmark-methodology.md
│   └── product-validation.md
├── src/main/java/com/example/resq/
│   ├── ResqApplication.java
│   ├── config/
│   │   ├── ExecutorConfig.java
│   │   └── SchedulingConfig.java
│   ├── job/
│   │   ├── JobController.java
│   │   ├── JobService.java
│   │   ├── JobRepository.java
│   │   ├── JobEntity.java
│   │   ├── JobStatus.java
│   │   ├── JobType.java
│   │   ├── JobRequest.java
│   │   ├── JobResponse.java
│   │   └── JobWorker.java
│   ├── execution/
│   │   ├── JobExecutor.java
│   │   ├── JobHandlerRegistry.java
│   │   └── SimulatedJobExecutor.java
│   ├── claim/
│   │   ├── JobClaimRepository.java
│   │   ├── LeaseService.java
│   │   └── RecoveryScanner.java
│   ├── retry/
│   │   └── RetryPolicy.java
│   ├── attempts/
│   │   ├── JobAttemptEntity.java
│   │   └── JobAttemptRepository.java
│   └── common/
│       └── ApiExceptionHandler.java
├── src/main/resources/
│   ├── application.yml
│   └── db/migration/
│       └── V1__create_jobs_and_attempts.sql
├── src/test/java/com/example/resq/
│   ├── unit/
│   └── integration/
└── dashboard/                # Add only in a later phase
    └── ...
```

This is a **suggested structure, not an assertion that these files exist**. Keep modular boundaries simple; add packages as needed, not for appearance.

---

## 10. Approved seven-phase roadmap (7 November 2026)

Advance by tested exit criteria, not dates. Tests, security, evidence, documentation, and developer feedback accompany every phase. This migration/documentation task approves no implementation in these phases.

### Phase 1 — Supabase PostgreSQL

**IN PROGRESS:** Supabase Free Session Pooler port 5432 JDBC/TLS manually TESTED by user using LibPQFactory, sslmode=verify-full and Supabase CA. SELECT 1 returned 1, exit 0; no migrations ran. Next milestone: Flyway migrations and durable job storage, awaiting approval. Agree schema/test isolation, roles, versioned jobs/attempts storage and constraints; idempotency/submission/query APIs remain planned. Return 202 only after a successful commit when submission is implemented.

**Exit evidence:** basic JDBC connection manually verified; migrations, invalid/duplicate/concurrent submissions and retrieval after restart still need implementation and executable evidence. Use isolated database/schema and explicit safe cleanup. No Docker, WSL, Linux, local PostgreSQL or substitute database for this setup; SELECT 1 does not complete Phase 1.

### Phase 2 — ResQ Core Engine

**PLANNED:** Background polling, bounded workers, registered handlers, attempt history, retry classification/backoff, concurrency-safe claims, durable leases/renewal, fenced outcomes, crash recovery, audited manual requeue, metrics, and reliability/failure-injection tests. Existing pure policies/handler/registry are tested components, not a running engine.

**Exit evidence:** successful execution, transient recovery, permanent/exhausted DEAD state, two-worker claim races, crash recovery, stale-update rejection, reproducible tests and measurements. Preserve short transactions and handler idempotency; retries do not guarantee exactly-once external effects.

### Phase 3 — Razorpay Test Mode

**PLANNED:** Validate signed payment webhooks, deduplicate event deliveries using durable constraints, and atomically record events with payment-confirmation jobs. Acknowledge only durable acceptance; handle redelivery and out-of-order events. Never process real payments during development; Test Mode only.

**Exit evidence:** valid/invalid signatures, duplicate and reordered events, crash/replay behavior, and durable job creation verified with test events. No payment integration exists yet.

### Phase 4 — Email Delivery

**PLANNED:** Real confirmation-email handlers with validated inputs, protected provider credentials, bounded timeouts, transient/permanent error classification, and ResQ-owned retries. Choose the provider later. Use durable business idempotency keys and provider deduplication when supported; document the uncertain-outcome window if delivery succeeds before recording completion.

**Exit evidence:** controlled delivery, safe replay/deduplication, retry/exhaustion behavior, and no secrets or private payloads exposed. No email provider is configured yet.

### Phase 5 — React Dashboard

**PLANNED:** Chosen React + TypeScript monitoring interface after backend reliability: jobs, statuses, attempt timelines, sanitized failures, retries, worker activity, and metrics. Authenticate/authorize operator controls. No dashboard implementation or dependencies yet.

**Exit evidence:** an independent user can inspect/recover work safely, with understandable limitations and verified API behavior.

### Phase 6 — Google Cloud Deployment

**PLANNED:** Select the deployment service explicitly; securely deploy Java 25 ResQ with HTTPS, secrets/environment configuration, restricted database access, connection/concurrency budgets, health, logging, monitoring, upgrade/backup/restore and rollback procedures. Review costs and obtain approval before enabling paid services. Supabase Free does not imply all other services are free.

**Exit evidence:** authorized deployment, secure access, operational checks, restart recovery, documented costs and responsibilities. No cloud resources provisioned or deployed yet.

### Phase 7 — Google Cloud Workflows

**PLANNED:** A meaningful multi-step business workflow coordinating ResQ and external services. Workflows owns cross-service orchestration; ResQ owns each individual job's execution, retries, and recovery. Use stable operation/job IDs and status/callback contracts, rather than resubmitting a business action on every workflow retry.

**Exit evidence:** failure/replay tests prove one clear retry owner per boundary and document unavoidable side-effect uncertainty. No Workflows resource or workflow exists yet.

Cross-cutting: keep the product-validation plan in Section 14, original failure matrix in Section 11, and actual benchmark evidence in Section 12. Original effort ranges were estimates for the earlier scope, not deadlines for payment/email/cloud integration; preserved in Section 22.

---

## 11. Test plan and failure matrix

Use **Boot-managed JUnit 6 + Mockito** for pure policy tests and **MockMvc** for API contracts. Verify locking, transactions, uniqueness, idempotency, and recovery against real Supabase PostgreSQL using an explicitly isolated test database/schema in a separately authorized live batch. Historical user JDBC/TLS/SELECT 1 evidence does not verify migration or persistence behavior. The original Testcontainers suite is retained as historical test code and not executed in the current Docker-free setup; do not replace PostgreSQL with an in-memory database.

| Scenario | Expected behavior | Test type |
|---|---|---|
| Valid submission | Persist job; return `202` with ID | API integration |
| Unsupported job type | Clear, consistent validation response | API integration |
| Successful handler | Job reaches `COMPLETED` | Integration |
| Transient failure once | Attempt recorded; later retry succeeds | Unit + integration |
| Permanent error | No pointless retries; job becomes `DEAD` | Unit + integration |
| Retry limit reached | Exactly configured number of attempts; state `DEAD` | Unit + integration |
| Same idempotency key and payload | Existing job or explicitly documented equivalent | DB concurrency/integration |
| Same key with different payload | Conflict response | DB integration |
| Concurrent submission race | At most one logical job created for a key | DB integration |
| Restart with pending jobs | Jobs remain and are processed after restart | Integration |
| Two workers claim same eligible row | Only one wins *current claim epoch* | DB integration |
| Worker dies while processing | Lease expires; attempt abandoned; recovery proceeds | Failure-injection |
| Old worker completes after losing lease | Stale update rejected; new claim state preserved | DB integration |
| Temporary database outage | Errors are surfaced and safely handled; no invented success | Integration |
| Authorized manual retry | Audited transition to `PENDING`, per reset policy | API integration |
| External side effect followed by crash | Demonstrate risk of duplicate execution and document mitigation | Failure-injection |
| Kafka consumer restarts (optional) | Redelivery handled idempotently | Kafka integration |

### Additional revised-roadmap test obligations (PLANNED)

- Supabase: TLS/trust and connection-mode checks, isolated migrations, privilege limits, outages and restart persistence.
- Razorpay: Test Mode only; raw-body signature validation, invalid signatures, duplicate events, out-of-order events, durable acceptance/crash windows.
- Email: provider success/temporary/permanent errors, timeouts/uncertain outcomes, deduplicated business operation, ResQ attempt budgets.
- Dashboard/cloud: protected operator actions, sanitized views, HTTPS/secrets, operational signals, and reviewed costs before paid services.
- Workflows: orchestration replay/redelivery, stable ResQ job IDs, separate transport/job retry ownership, duplicate external-effect prevention/limitations.

### Useful failure-injection demos

1. Fail a handler once, then succeed on a retry.
2. Force a permanent failure until the job becomes `DEAD`.
3. Kill a worker after it claims a job; allow lease expiration and recovery.
4. Run two workers against the same database; assert safe claiming.
5. Make a worker lose its lease; confirm fenced database updates.
6. Restart the entire app and show persisted work remaining.

Do not describe a test as passing until there is actual executable evidence and reproducible output.

---

## 12. Benchmarking, observability and evidence

**Record these actual measurements:**

- **Throughput:** jobs completed per second, reported with worker count and workload type.
- **Queue wait:** acceptance to first execution start.
- **Execution duration:** time spent in a handler.
- **End-to-end latency:** acceptance to terminal state, including retries.
- **p50 / p95 latency:** distribution, not just an average.
- **Retry recovery rate:** fraction of intentionally transient failures that eventually finish.
- **Dead job count:** attempts exhausted or permanent failures.
- **Duplicate side-effect count:** for a controlled, explicitly idempotent handler.
- **Crash recovery time:** elapsed time between simulated crash and successful resumption.
- **Resource use:** CPU/memory and PostgreSQL connection utilization when possible.

**Suggested reproducible experiment:** Submit a known batch with a controlled 20% transient failure pattern; run with retries disabled and enabled; compare successful completions and p95 latency. Include dataset, hardware, Java version, Spring Boot version, PostgreSQL version, batch size, executor size, test duration, and scripts.

### Benchmark record template

| Metric | Actual measured value | Conditions |
|---|---|---|
| Throughput | _Not yet measured_ | _Record worker count and job type_ |
| p95 end-to-end latency | _Not yet measured_ | _Record sample size_ |
| Retry recovery rate | _Not yet measured_ | _Record simulated failures_ |
| Recovery time after crash | _Not yet measured_ | _Record lease duration_ |
| Duplicate side effects in controlled test | _Not yet measured_ | _Document handler idempotency_ |

**Do not invent throughput claims or promise no duplicate execution for all external side effects.**

---

## 13. Security and operational design

Before ResQ is exposed beyond a trusted development environment, address:

- **Authentication and authorization:** Protected admin/operate/retry functions; never assume a dashboard is private solely because it has a non-obvious URL.
- **Payload safety:** Schema validation, job-size limits, redaction of PII/secrets, retention limits and log sanitization.
- **Handler safety:** Execute only explicitly registered job types; no Java class names, shell commands or arbitrary expressions from untrusted payloads.
- **Resource limits:** Bounded worker pool, bounded queue/poll batch, execution timeout policy, retry rate limits and maximum payload sizes.
- **DB safety:** Limited database credentials, connection pool tuning, transaction boundaries, migrations and backup/restore plan.
- **Operator controls:** Documented permissions and audit history for manual retry, cancellation (if introduced) and deletion.
- **Observability:** Structured logs with `job_id`, `attempt_number`, and correlation IDs; sanitized error summaries; health indicators and alerts if deployed.
- **Multi-tenant isolation:** Not part of MVP; must be designed explicitly before hosting unrelated customers.

**Caution:** A genuinely production-ready offering requires more work than a reliable portfolio prototype. Security, support, upgrades, backups, and deployment operations are independent deliverables.

---

## 14. Product strategy and competition

### 14.1 Established alternatives

| Product | Relevant capability | Consequence for ResQ |
|---|---|---|
| [JobRunr](https://www.jobrunr.io/en/documentation/) | Persistent JVM jobs, retries, distributed workers, dashboard | **Closest direct comparison; features alone are not enough to differentiate** |
| [Temporal](https://docs.temporal.io/) | Durable workflow execution and complex orchestration | Do not imitate its entire workflow scope |
| [Quartz](https://www.quartz-scheduler.org/) | Java job scheduling with mature operational patterns | Scheduling by itself is not a distinct selling point |
| [Spring Batch](https://docs.spring.io/spring-batch/reference/) | Batch processing, restartability, transactions | Recognize its distinct batch-processing focus |

**No claim of superior performance, reliability or simplicity is justified before a fair comparison.**

### 14.2 Proposed narrow value proposition

The **hypothesis** is that ResQ can make the failure lifecycle especially understandable for small Java teams:

- Clear per-attempt timeline: claimed → started → failed → scheduled retry → recovered.
- Explicit crash/lease recovery visibility.
- Understandable operational controls rather than opaque retry behavior.
- Documented native Java 25/Supabase Free setup, transparent limits and reproducible examples. (The original Docker setup is archived, not required.)

**Competitive risk:** JobRunr already has a strong dashboard, history and retries. A polished timeline by itself may not be enough. Learn what *specific* frustration existing users have before claiming an advantage.

### 14.3 Product packaging options

| Form | Initial recommendation | Why |
|---|---|---|
| Self-hosted REST service + registered handlers | **First usable release** | Matches current architecture and highlights system fundamentals |
| Embedded Java library / starter | **Investigate later** | Potentially easier developer integration, but requires design changes |
| Managed hosted SaaS | **Not yet** | Requires operational reliability, tenant isolation, billing, security and support |

### 14.4 Developer validation plan

1. Find a small group of Java/Spring developers who actually use background jobs.
2. Observe them setting up and running ResQ using written instructions alone.
3. Ask what breaks, what they find confusing, and what they already use instead.
4. Compare setup, reliability diagnostics and real integration effort with JobRunr.
5. Record whether testers return to use it again or request it for a real project.
6. Prioritize painful problems, not feature requests made only out of curiosity.

**Decision rule:** If the tool has no tested advantage or real usage, treat it as a portfolio project. That is a successful result for the learning objective, not a reason to invent a commercial story.

---

## 15. Optional Kafka architecture — only after the MVP is stable

```mermaid
flowchart LR
    Client[Client] --> API[Spring Boot API]
    API --> DB[(PostgreSQL)]
    API --> Outbox[(Outbox table in same DB transaction)]
    Outbox --> Publisher[Outbox publisher]
    Publisher --> Kafka[(Kafka topic: resq.jobs)]
    Kafka --> Consumer[Idempotent job consumer]
    Consumer --> Executor[Registered handler]
    Consumer --> DB
    Consumer --> DLQ[(Dead-letter topic)]
```

**Transactional outbox pattern:** Create both the job and the outbox event in the same PostgreSQL transaction. Separately publish pending events to Kafka and record publication state. This avoids the simple dual-write gap where a job is committed but its Kafka event is never published (or vice versa).

**Required caveats:**

- Outbox delivery may repeat; consumer must be idempotent.
- Kafka does **not** provide universal exactly-once business execution across external systems.
- Decide how Kafka retries, ResQ job retries and dead-letter handling interact, to avoid two conflicting retry systems.
- Test restart, duplicate delivery, unavailable broker, and partial failures against actual Kafka before claiming reliability. Kafka/Testcontainers were an original optional test option; neither is part of the current development setup or seven-phase roadmap.

Kafka demonstrates event-driven architecture; it should not be added just to increase the technology count on a resume.

---

## 16. Demo plan — 3–5 minutes

1. After Phase 1 verification, start ResQ with protected settings for Supabase Free PostgreSQL using documented native Java 25 instructions.
2. Submit a job and show immediate `202 Accepted` with a durable ID.
3. Poll its status and display `PENDING → PROCESSING → COMPLETED`.
4. Submit a known transient-failure job; show the failed attempt, backoff, retry and completion.
5. Submit a permanent-failure job; show `DEAD`, sanitized error and attempt timeline.
6. Re-submit with an idempotency key; demonstrate consistent deduplication and conflict behavior.
7. Demonstrate two workers or a crash/restart scenario; show lease recovery and correct state.
8. Display real test results and benchmark measurements, with environment details.
9. If built, show dashboard controls and optional Kafka failure recovery.

Only include a demonstration item once the corresponding feature is implemented and tested.

---

## 17. Resume and GitHub presentation

### Resume bullet — template only; do not use until implemented

> Built **ResQ**, a Java/Spring Boot background-job processing service with PostgreSQL persistence, asynchronous worker execution, bounded retries, idempotent submission, durable claim leases and inspectable execution history; verified reliability with concurrency and failure-injection tests, achieving **[actual measured throughput]** and **[actual p95 latency]** under **[documented test conditions]**.

If appropriate and actually implemented:

> Extended ResQ using Kafka and a transactional outbox to decouple event publication and job processing, with tests for consumer restarts, duplicate delivery and failure recovery.

### README should include

- Problem statement and what ResQ does **not** guarantee.
- Architecture diagram and why PostgreSQL is the first queue backend.
- Setup (Java 25/Maven, protected Supabase JDBC settings, TLS/connection-mode prerequisites; legacy Docker reference clearly separated).
- API requests and response examples.
- Job lifecycle and error classification.
- Concurrency, lease/fencing, and idempotency explanation.
- Unit/integration test instructions.
- Reproducible benchmark methods and **actual** numbers.
- Failure-injection demo script.
- Comparison to existing tools and honest project limitations.
- Known issues, future roadmap, contribution instructions/license (if open-sourcing).

**Strong portfolio signal:** A reproducible crash-and-recovery test and accurate explanation of what can still go wrong are more impressive than a long list of infrastructure logos.

---

## 18. Definition of done, split by maturity level

### A. Functional MVP

- [ ] Project builds and starts from documented instructions.
- [ ] PostgreSQL schema migrations run successfully.
- [ ] Valid/invalid job submissions behave consistently.
- [ ] Jobs can be created, listed and inspected over REST.
- [ ] Submission is non-blocking; execution happens in workers.
- [ ] Job and attempt history persists across restarts.
- [ ] Transient failure retries with bounded backoff.
- [ ] Exhaustion/permanent error becomes inspectable `DEAD`.

### B. Strong engineering portfolio

- [ ] Concurrent worker claims are transactionally safe.
- [ ] Leases, renewal and expired-claim recovery are tested.
- [ ] Stale-worker updates are fenced.
- [ ] Submission idempotency and conflicting key reuse are tested.
- [ ] External side-effect duplication limitations are documented.
- [ ] Integration tests use isolated real Supabase PostgreSQL with verified TLS/connection behavior; historical Testcontainers plans retained separately.
- [ ] A repeatable crash/failure-injection demo works.
- [ ] Metrics, logs and health endpoints are present.
- [ ] Benchmark results are measured and reproducible.
- [ ] Native Java 25/Maven + Supabase Free instructions work independently; no Docker/WSL/Linux/local PostgreSQL requirement.

### C. Usable software

- [ ] Independent developer completes installation and first job.
- [ ] Clear and safe handler extension/integration story exists.
- [ ] Job monitoring, filtering and recovery are understandable.
- [ ] Authentication, permissions and payload redaction exist for non-local access.
- [ ] Real user feedback is recorded and used to prioritize changes.
- [ ] Known limitations, upgrade approach and operational responsibilities are documented.

### D. Optional expansion

- [ ] Kafka added for an evidenced use case, not résumé decoration.
- [ ] Transactional outbox, consumer idempotency and dead-letter behavior tested.
- [ ] SDK, hosted deployment or multi-tenant plans supported by actual developer need.

---

## 19. Risk register and decisions

| Risk | Impact | Mitigation / decision |
|---|---|---|
| Confusing retries with exactly-once | Duplicate external effects | Document at-least-once and use idempotent handlers |
| Crash leaves `PROCESSING` permanently stuck | Lost progress | Worker leases + recovery scanner |
| Stale worker commits after lease loss | Corrupts recorded state | Fenced updates with claim version/token |
| Long database transactions during execution | Contention/locks | Claim quickly, commit, execute outside transaction |
| Unbounded concurrency | Service overload | Bounded executor/poll batch, timeouts and backpressure |
| Kafka dual-write failure | Lost or duplicate event signals | Transactional outbox + idempotent consumer |
| Sensitive payloads exposed in dashboard/logs | Security/privacy incident | Validation, redaction, access control, retention policies |
| Trying to compete with Temporal/JobRunr immediately | Overbuilding, no users | Narrow hypothesis and early developer validation |
| Adding a dashboard before reliability | Attractive demo, brittle backend | Reliability and tests before UI |
| Original time estimate too optimistic | Rushed/incomplete work | Milestone exit checks and flexible effort ranges |

### Current decisions

- **Use:** Java 25 + Spring Boot 4.1.2 + Maven + Supabase Free PostgreSQL + JPA/Hibernate + Flyway.
- **Architectural starting point:** Database-backed modular monolith.
- **First supported work:** Simulated registered handlers, no arbitrary execution.
- **Priority:** Supabase durability/idempotency/APIs → reliable core engine → Razorpay Test Mode → email → React dashboard → Google Cloud deployment → Google Cloud Workflows. Tests, security, usability, and feedback span every phase.
- **Delay:** Kafka, Kubernetes, Redis, full SaaS; dashboard only in Phase 5, cloud in Phase 6, Workflows only in Phase 7. No real payments in development.
- **Claims policy:** No fabricated benchmarks, adoption claims, guarantees or completed features.
- **Planning style:** Flexible milestone completion; no imposed daily schedule.

---

## 20. Persistence verification handoff (separate live authorization required)

30 December: offline API/services and selected execution primitives are now implemented. Follow docs/database/provider-verification-checklist.md before any live action. Resolve provider choice and safe isolated scope, verify persistence/API behavior, then separately approve engine integration. The numbered original sequence below is historical planning, not authorization or a claim that code is absent.

1. Basic Session Pooler JDBC/TLS connectivity is manually verified. Agree isolated schema/test scope, migration/runtime privileges, connection budget, protected inputs and limits before any database writes; current Git publication approval does not authorize migration execution.
2. In a separately approved batch, configure/verify Flyway migrations and JPA persistence against the isolated hosted database/schema. Do not install/run Docker, WSL, Linux or local PostgreSQL.
3. Agree jobs/attempts schema and idempotency fingerprint/uniqueness contracts; implement versioned migrations, durable submission/query APIs, and consistent errors.
4. Prove invalid requests, duplicate-key races, commit-before-202 acceptance, and retrieval after restart with real PostgreSQL evidence. Do not expose a functioning submission route before persistence.

**Existing evidence:** preserve historical Batch 2/migration results of 72 tests; latest Codex database-independent run passed 158 with packaging. User supplied DB_CHECK_OK for SELECT 1 over verified TLS, exit 0, using LibPQFactory/verify-full/Supabase CA; no migrations ran. Agent did not read private inputs or connect. This does not verify JPA/Flyway, durable storage, payments/email/dashboard/cloud/workflows.

**First phase exit criterion:** a submitted job is durably stored in Supabase PostgreSQL and retrievable after ResQ restart. Workers follow in Phase 2. Next batch needs explicit user approval.

---

## 21. Reference documentation

Official sources to consult when implementation starts (versions and APIs should be verified again at that time):

- [Spring Boot reference and system requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [PostgreSQL `SELECT` / `SKIP LOCKED` documentation](https://www.postgresql.org/docs/current/sql-select.html)
- [Supabase PostgreSQL connections](https://supabase.com/docs/guides/database/connecting-to-postgres)
- [Supabase billing/plans](https://supabase.com/docs/guides/platform/billing-on-supabase)
- [Razorpay webhook validation/testing](https://razorpay.com/docs/webhooks/validate-test)
- [Google Cloud Workflows overview](https://cloud.google.com/workflows/docs/overview)
- [Testcontainers for Java — legacy reference](https://java.testcontainers.org/)
- [JobRunr documentation](https://www.jobrunr.io/en/documentation/)
- [Temporal documentation](https://docs.temporal.io/)
- [Quartz Scheduler](https://www.quartz-scheduler.org/)
- [Spring Batch reference](https://docs.spring.io/spring-batch/reference/)
- [Apache Kafka documentation](https://kafka.apache.org/documentation/)

---

### Final guiding principle

**ResQ should earn its reputation through failure handling and evidence, not through the number of technologies used.** Build the database-backed engine first, prove correctness, make the integration experience approachable, and then learn whether real developers want it. A technically sound open-source portfolio project is already a worthwhile outcome; a commercial product is a separate milestone that must be validated.

## 22. Superseded planning reference — 3 November 2026

Historical reference only, not current instructions. Java 21, local Docker/Compose, original phase numbering, and effort estimates below were superseded on 7 November by Sections 4, 10, and 20. Preserve them to explain earlier code, failure tests, and decisions. No original retry/lease/fencing/idempotency failure model or test matrix was removed.

### Original stack and rationale

#### 4. Technology stack and rationale

| Area | Choice | Purpose | Phase |
|---|---|---|---|
| Programming language | **Java 21 LTS** | Typed Java backend, concurrency utilities | Foundation |
| Framework | **Spring Boot 4.1.x** | REST API, DI, lifecycle, scheduling, observability | Foundation |
| Build | **Maven** | Dependencies, testing and packaging | Foundation |
| REST | **Spring Web** | Submit/query/retry jobs | Foundation |
| Validation | **Jakarta Bean Validation / Spring Validation** | Request and payload validation | Foundation |
| Persistence | **PostgreSQL** | Durable job state, attempts, transactional claiming | Foundation |
| Data layer | **Spring Data JPA** plus **native SQL** for claims | CRUD and efficient queue locking | Foundation / reliability |
| Database schema | **Flyway** | Versioned migrations | Foundation |
| Async execution | **Spring Scheduling + bounded Java executors** | Polling, dispatch and worker concurrency | Job engine |
| Transactions | **Spring transactions / PostgreSQL locks** | Atomic state transitions and safe claims | Reliability |
| Unit tests | **JUnit 5, Mockito** | Retry/state logic | Testing |
| Integration tests | **Spring Boot Test, Testcontainers** | Verify PostgreSQL semantics and failure behavior | Testing |
| Containers | **Docker, Docker Compose** | Reproducible local deployment | Usability |
| Observability | **Spring Boot Actuator, Micrometer** | Health, operational metrics | Testing / usability |
| API tooling | **curl / Postman; OpenAPI docs optional** | Integration and interactive debugging | Foundation / polish |
| Dashboard | **React + TypeScript** | Inspect jobs, errors and workers | Later product phase |
| Messaging | **Apache Kafka + Spring for Apache Kafka** | Optional event-driven processing | Optional expansion |

**Version note (as of document date):** Spring Boot 4.1.x is the chosen release line; use a tested patch release and verify compatibility with the current Spring Initializr and each dependency. Java 21 is supported by this line. Do not mix incompatible Spring Boot starter and Flyway versions. See [Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html).

**Avoid in the first version:** Redis, Kubernetes, unnecessary microservices, a premature Kafka cluster, and an elaborate frontend.

---

### Original roadmap and effort estimates

#### 10. Milestone-based engineering and product roadmap

**Work style:** Progress by **exit criteria**, not mandatory daily assignments. Do not move forward simply because a calendar date arrives. These milestones are dependent; product usability is not a substitute for correctness.

##### Phase 1 — Build the foundation

**Build:** Spring Boot project, Maven configuration, PostgreSQL connection, Flyway migrations, job entity/DTOs, validation, create/get/list endpoints, consistent errors.

**Exit check:** A job can be created, retrieved and listed; it survives restarting the app; an invalid request is rejected clearly.

**Do not build yet:** Kafka, frontend, complicated workers.

##### Phase 2 — Build the asynchronous job engine

**Build:** Scheduled DB polling, bounded executor, registered simulated handlers, `PENDING → PROCESSING → COMPLETED`, attempt history and timestamps.

**Exit check:** API submission returns promptly while the worker finishes independently. Restarting between submission and processing does not lose a waiting job.

##### Phase 3 — Engineer reliability

**Build:** Classification of failures, bounded exponential backoff, dead-job handling, idempotent submission, transactional claiming, worker leases, claim fencing, expired-lease recovery, manual requeue with audit trail.

**Exit checks:**

- Transient failure is retried and can recover.
- Permanent failure or attempt exhaustion ends as `DEAD`.
- Two workers do not claim the same job in the same lease epoch.
- Crashed workers leave recoverable work.
- A stale worker cannot overwrite the new claim's state.
- Reused idempotency keys behave consistently.

**Key limitation to document:** External side effects may be repeated unless the handler itself is idempotent.

##### Phase 4 — Prove correctness and measure performance

**Build:** Unit and Testcontainers integration tests, failure-injection harness, structured logs, Actuator health, metrics, repeatable load test, documented limitations.

**Exit check:** The full critical test matrix passes reproducibly and a benchmark report states hardware, test size, workload mix, failure injection and actual results.

##### Phase 5 — Make ResQ usable by another developer

**Build:** Docker Compose setup; `.env.example`; well-structured README; API examples/OpenAPI; minimal dashboard (React + TypeScript if it adds genuine usability); security for any deployment beyond local/trusted use.

**Dashboard functions:** Jobs by status, search/filter, per-job attempt timeline, sanitized error summaries, retry controls, worker health and basic system metrics.

**Exit check:** A developer unfamiliar with ResQ can install, submit, inspect, retry, and understand limitations without your help.

##### Phase 6 — Product validation

**Build/learn:** Invite a small number of Java backend developers to trial it. Watch real installations and ask what they cannot do with their current tools. Record failed installs and confusing API semantics. Test the positioning against JobRunr before making product claims.

**Exit check:** Evidence of actual usefulness: repeated use, concrete requests for improvements, or clear adoption interest. If that signal does not appear, continue it as a strong portfolio project rather than forcing a startup narrative.

##### Phase 7 — Expand only when justified

**Possible additions:** Java integration SDK, registered external worker adapters, Kafka + outbox, dead-letter topic, more robust scheduling, priority queues, team access controls, multi-tenancy, hosted deployment.

**Exit check:** Every new feature solves a documented problem. Kafka is an optional architecture demonstration, **not** a prerequisite for a strong resume.

##### Effort estimates (rough, not deadlines)

| Outcome | Illustrative focused effort |
|---|---:|
| Basic persistent REST API plus worker | **20–35 hours** |
| Reliability engineering, concurrency and recovery tests | **35–60 additional hours** |
| Dashboard, packaging, docs and benchmarks | **20–40 additional hours** |
| Product validation, customer support, optional Kafka | **Open-ended** |

At approximately 2 hours/day these milestones will take multiple weeks. The original specification's **2-week MVP estimate** is optimistic for someone still learning Spring, JPA and concurrency. Time estimates depend heavily on prior experience, bugs, tests and integration complexity.

---

### Original next-step proposal

#### 20. Next concrete implementation step

**Implement Phase 1:**

1. Initialize a Maven project with Java 21 and a compatible Spring Boot 4.1.x patch.
2. Add Spring Web, Data JPA, Validation, PostgreSQL Driver, Flyway, Actuator and test dependencies.
3. Run PostgreSQL locally (preferably via Docker Compose).
4. Create `V1__create_jobs_and_attempts.sql` with agreed initial schema.
5. Implement `POST /api/v1/jobs`, `GET /api/v1/jobs/{id}`, `GET /api/v1/jobs`.
6. Test invalid requests, duplicate keys and persistence after process restart.

**First exit criterion:** A submitted job is durably stored and can be retrieved after restarting ResQ. It does **not** have to execute yet; that comes in Phase 2.

---
