# Database-independent batch: engineering report and ownership guide

Date: 30 December 2026. Authorized scope: the owner's attached database-independent development request. The existing audit report and its uncommitted memory entry were preserved.

## 1. Executive summary

Implemented real production controller/application-service foundations backed by the existing PostgreSQL repositories, and independent one-attempt execution/capacity/lease decision components. No fake production storage was added. **211 offline tests passed**, zero failures/errors/skips; default offline Maven verify packaged the application successfully. PostgreSQL hosting remains under evaluation; no provider was selected, connected or migrated.

Submission reads a stored row and returns only after its transaction manager successfully completes commit. Mock tests demonstrate control flow and error handling; they do not prove real commit, uniqueness, PostgreSQL SQL, durability, locking or restart behavior. No production scheduling, claiming, renewal or recovery is enabled. ResQ remains **IN PROGRESS**, not a verified functional MVP.

## 2. Completed tasks

- Production POST/get/list/filter endpoints, explicit submission/query transaction boundaries, semantic fingerprinting and optional keyed idempotency logic.
- Safe consistent 400/404/409/503 handling; no accepted response when transaction begin/repository/readback/commit fails.
- Bounded immutable page response; stable newest-first sorting by createdAt/id; page >= 0, size 1–100.
- Shared transient/permanent job exceptions; conservative failure classification; outcome/retry decision models and synchronous single-attempt coordinator using the existing registry, policy and status graph.
- Validated worker settings; explicitly constructed executor with capacity reservations and no waiting job queue; pure claim identity/version/expiry checks.
- Default Maven test separation using JUnit tags. Retained legacy Docker source/history and existing tests; hosted tests require deliberate selection and an acknowledgment property.
- Live fixture hardening in source only: targeted cleanup/mutations, generated keys, pinned checked Flyway URL, structured SQLState assertions and a positive UPDATE privilege check. Compiled, not executed.
- Provider verification checklist, API document, plan, current README/spec/proposal/memory status and this learning report. Seven-phase order retained.

## 3. Files created and modified

Paths below are relative to repository root.

| Area | Created | Modified |
|---|---|---|
| `src/main/java/com/example/resq/job/` | JobController.java, JobSubmissionService.java, JobQueryService.java, RequestFingerprint.java, JobPageResponse.java, JobExceptions.java | JobResponse.java |
| `src/main/java/com/example/resq/execution/` | TransientJobFailure.java, PermanentJobFailure.java, FailureKind.java, ExecutionOutcome.java, ExecutionDecision.java, ExecutionCoordinator.java, WorkerSettings.java, ClaimLease.java, BoundedJobExecutor.java | GenerateReportHandler.java |
| `src/main/java/com/example/resq/common/` | — | ApiExceptionHandler.java |
| `src/test/java/com/example/resq/job/` | JobFixtures.java, RequestFingerprintTests.java, JobSubmissionServiceTests.java, JobQueryServiceTests.java, JobControllerTests.java | JobApiContractTests.java |
| `src/test/java/com/example/resq/execution/` | ExecutionCoordinatorTests.java, ClaimLeaseTests.java, BoundedJobExecutorTests.java | GenerateReportHandlerTests.java, JobHandlerRegistryTests.java |
| Existing database/legacy tests | — | `src/test/java/com/example/resq/database/JobPersistenceIT.java`, `src/test/java/com/example/resq/ResqApplicationTests.java` |
| Build | — | pom.xml: configure existing managed Surefire plugin; no new library/plugin version |
| Documentation | `docs/plans/2026-12-30-offline-development.md`, `docs/api/jobs-api.md`, `docs/database/provider-verification-checklist.md`, this report | README.md, CODEX.md, ResQ_Project_Specification_Updated.md, docs/proposals/member1-persistence-and-job-api.md, src/main/resources/db/migration/README.md |

No changes to application.yml, V1 SQL, provisioning roles SQL, entities/repositories, public environment inputs or dependency declarations. No installations, credentials, live database operations, commits or pushes. Ignored target build outputs/logs regenerated.

## 4. Decisions and component ownership

| Component | Problem / how it works | Why selected / interaction | Test/debug and concepts to understand |
|---|---|---|---|
| JobController | Binds validated POST request, returns 202/Location only after service returns; exposes get/list | Thin HTTP adapter; delegates all storage/transaction decisions | JobControllerTests uses real controller/services, mocked storage/transaction manager. Learn binding, HTTP codes, exception advice. |
| JobSubmissionService | Validates key, begins READ COMMITTED transaction, inserts or reads existing, compares fingerprint, reads actual row, maps response, completes commit | TransactionTemplate makes commit boundary explicit and testable without Spring proxy tricks. Reuses existing SQL/repository. No UUID-only fallback. | Inspect ordered insert/read/commit interactions; begin/insert/commit/readback failures cannot produce 202. Learn outer transaction ownership and uncertain commit. |
| Ambient transaction guard | Rejects submission inside an already active transaction | A public successful return must not imply an outer webhook transaction committed. No REQUIRES_NEW shortcut. Future atomic webhook API remains separate design. | Service test sets synthetic active-transaction flag and verifies no storage access. It is not a real nested-transaction integration test. |
| RequestFingerprint | Hashes version + length-prefixed validated UTF-8 semantic fields using standard SHA-256 | Stable across report-name trimming/JSON order; no custom cryptographic scheme or input concatenation ambiguity; matches VARCHAR(80) | Tests equivalence, changed fields/mode and storage format. Debug normalized values with synthetic data, not private payloads. |
| JobQueryService / JobPageResponse | Read-only transactions, fixed sort, bounded page inputs, explicit immutable response | Avoids exposing JPA entities or unstable Spring Page serialization as the HTTP contract | Tests filter routing, pagination, immutable lists, not-found, storage failure. Learn database pagination and mapping inside transaction. |
| JobResponse / JobExceptions / advice | Public snapshot excludes payload/fingerprint; raw last_error replaced by a fixed summary; storage causes remain internal | No trusted raw-error writer exists yet; privacy takes priority over displaying arbitrary text | Tests inject synthetic PRIVATE markers into repository failures and stored text. Understand safe API errors vs internal causes. |
| Shared failure exceptions / FailureKind | Explicit transient/permanent handler signals; unwraps only known async wrappers; other failures UNEXPECTED | Generic worker must not depend on report-specific exception classes or guess retries from message text | Existing handler/registry tests retained with shared exception types; coordinator tests cover wrapped signals and unknown errors. |
| ExecutionOutcome / ExecutionDecision | Immutable result or safe failure category; valid COMPLETED/RETRY_WAIT/DEAD plus optional positive delay | Separates running a handler from saving state or scheduling work; constructor rejects inconsistent combinations | Tests invalid model states and retry exhaustion. Success result is internal, not automatically persisted or exposed through HTTP. |
| ExecutionCoordinator | Executes exactly one registered attempt in PROCESSING, delegates retry calculation, checks legal transition | Reuses JobStatus/RetryPolicy/registry; no duplicate scheduling policy, Spring registration or hidden retries | Simulated success, transient then success, permanent failure, exhaustion, unknown error, invalid states/counts. No sleep or DB write. |
| WorkerSettings | Positive parallelism/durations; renewal interval shorter than lease | Fail early on invalid future worker settings; does not start anything | Configuration tests; executionTimeout is validated only, not enforced by a timer or interruption mechanism. |
| BoundedJobExecutor | Semaphore reservation before dispatch; fixed pool and zero-capacity handoff; rejection returns false; finally releases slot | Future claimer can reserve capacity before acquiring durable jobs. No in-memory waiting job queue or queue-as-storage workaround | Tests running saturation, competing reservations, double close/dispatch, rejection after shutdown and exceptional task completion. Learn reservation lifecycle and shutdown. |
| ClaimLease | Compares ID/state/owner/version and database-time expiry; exact expiry is expired | Pure advisory predicate useful for decisions; SQL must enforce it atomically against concurrent changes | Tests owner/version/ID/state mismatches and exact boundary. Not a substitute for locking, lease persistence or fencing SQL. |

Unknown runtime handler failures conservatively produce an UNEXPECTED/DEAD decision, not automatic retries. Explicit transient failures alone retry while budget remains. JVM Errors are not swallowed by the coordinator. The executor releases capacity in finally even on task failure; an uncaught task failure emits only a fixed safe warning. Future callers must capture/record execution outcomes and handle failed dispatch; no recovery mechanism is implemented here.

Closing an unused reservation releases it once; closing a dispatched/running reservation cannot release its capacity early. Executor close requests graceful shutdown and does not await or forcibly interrupt hung tasks. A brief worker handoff can reject dispatch even after a reservation is obtained; the caller must treat false as a failed dispatch and resolve any durable claim in a future integration. No scheduling/claims are wired now.

## 5. Component interaction diagrams

```mermaid
flowchart LR
    HTTP[Production JobController] --> Submit[JobSubmissionService]
    HTTP --> Query[JobQueryService]
    Submit --> Fingerprint[RequestFingerprint]
    Submit --> TX[TransactionTemplate]
    Query --> TX
    TX --> Repository[Existing JobRepository]
    Repository -. unverified SQL and durability .-> DB[(PostgreSQL provider pending)]
    Submit --> Snapshot[JobResponse safe mapping]
    Query --> Snapshot
    HTTP --> Advice[ApiExceptionHandler]
    Mock[Offline tests mock repository and transaction manager] -.-> TX
    classDef tested fill:#dcfce7,stroke:#15803d,color:#111827;
    classDef pending fill:#fef3c7,stroke:#b45309,color:#111827;
    class HTTP,Submit,Query,Fingerprint,TX,Snapshot,Advice,Mock tested;
    class Repository,DB pending;
```

Green means offline-tested application behavior, not live HTTP/database verification.

```mermaid
sequenceDiagram
    participant C as Controller
    participant S as Submission service
    participant T as Transaction manager
    participant R as Repository
    C->>S: Validated request / optional key
    S->>T: Begin READ COMMITTED
    S->>R: InsertIfAbsent
    alt New row
      S->>R: Read row by generated ID
    else Duplicate key
      S->>R: Read existing row; compare semantic fingerprint
    end
    S->>T: Commit
    alt Commit succeeds
      S-->>C: Stored snapshot
      C-->>C: Build 202 + Location
    else Begin/query/commit failure
      S-->>C: Safe Unavailable exception
      C-->>C: Advice returns 503, no Location
    end
    Note over T,R: T and R are mocks in current verification; no real PostgreSQL behavior proved
```

```mermaid
flowchart TB
    Reserve[Explicit capacity reservation] --> Dispatch[Dispatch one Runnable or reject]
    Dispatch --> Coordinator[One-attempt ExecutionCoordinator]
    Coordinator --> Registry[Existing JobHandlerRegistry]
    Registry --> Handler[Simulated report handler]
    Handler --> Classification[FailureKind or success]
    Classification --> Policy[Existing RetryPolicy / JobStatus]
    Policy --> Decision[ExecutionDecision only]
    Lease[ClaimLease advisory owner/version/expiry checks]
    Future[PLANNED transactional claim/outcome/renewal/recovery] -.-> Lease
    Future -.-> Reserve
    Decision -. future fenced persistence .-> Future
    classDef offline fill:#dcfce7,stroke:#15803d,color:#111827;
    classDef planned fill:#dbeafe,stroke:#1d4ed8,color:#111827;
    class Reserve,Dispatch,Coordinator,Registry,Handler,Classification,Policy,Decision,Lease offline;
    class Future planned;
```

## 6. Actual verification

Final command using the existing IntelliJ-bundled Maven executable:

```text
mvn -o -B -ntp verify
BUILD SUCCESS; exit 0; 16.585 seconds
211 tests; 0 failures; 0 errors; 0 skipped
```

Final log: `target/offline-batch-2026-12-30-final.log`; generated XML: `target/surefire-reports`. Build includes compilation, tests and executable JAR packaging. No dependency download or installation. This was incremental verify, not a fresh-machine or live-server verification.

| Scope | Cases |
|---|---:|
| Existing diagnostic/routing/URL tests | 92 |
| Existing column-name/wiring tests, no real DB | 2 |
| Existing lifecycle/retry/payload/handler/registry/original MockMvc harness | 72 |
| New RequestFingerprintTests | 1 |
| New JobSubmissionServiceTests | 16 |
| New JobQueryServiceTests | 4 |
| New production JobControllerTests | 13 |
| New ExecutionCoordinatorTests | 5 |
| New ClaimLeaseTests/settings checks | 2 |
| New BoundedJobExecutorTests | 4 |
| **Total** | **211** |

There are 45 additional cases relative to the audit's 166, plus updated retained tests. Parameterized invocations are cases, not feature counts. Default verify executed neither JobPersistenceIT nor legacy ResqApplicationTests: excluded classes are not passing integration tests. Diagram source is included; rendering was not executed.

## 7. Errors, fixes and audit follow-up

- First new build failed at test compilation because wildcard Mockito/Hamcrest imports made startsWith/any ambiguous. Replaced the Hamcrest wildcard with explicit imports and qualified the header matcher. No runtime or SQL failure occurred in that run.
- Next default offline verify passed 210 tests. Subsequent targeted live-fixture hardening compiled and the additional competing-reservation test brought the final pass to 211.
- Audit F02/F06 fixture hazards addressed in source: no full-table cleanup, scoped mutation SQL, per-invocation key prefix, positive UPDATE check and expected SQLState assertions. These corrections remain live-unverified; privileges/SQL behavior cannot be claimed from compilation.
- F03 supported offline workflow addressed through tags/guarded manual live selection; no Failsafe execution or provider test auto-enabled.
- F05 transaction ambiguity avoided by explicit public outer-transaction ownership. Future webhooks remain out of scope.
- F12 report-specific failures replaced by shared types; existing handler test behavior preserved.
- Current status documentation now leads with this batch; dated audit/history remain evidence of earlier states. Startup/log privacy review and narrow repository surface remain future work, not silently fixed.

## 8. Updated feature matrix and limits

| Feature | Status | Scope / remaining verification |
|---|---|---|
| Production submit/get/list API and application logic | TESTED offline; real integration pending | MockMvc + real service/control flow, mocked repository/transaction manager |
| Fingerprint and duplicate/conflict decisions | TESTED offline | Real unique-index races/isolation/rollback behavior pending |
| Commit-before-success control flow | TESTED offline | Mock manager begin/commit failures; real transaction manager/PostgreSQL commit behavior pending |
| PostgreSQL SQL/entities/repositories | IMPLEMENTED | Existing code unchanged; migration, mapping/types/query/grants unverified |
| Single-attempt classification/outcome/retry decisions | TESTED offline | No scheduling, persistence or external effects |
| Worker settings/capacity helper | TESTED offline | Explicitly instantiated in tests, no production worker registration |
| Advisory claim/expiry checks | TESTED offline | No atomic database enforcement or clock acquisition |
| Live test fixture changes | IMPLEMENTED, compiled only | Execution/cleanup/privilege behavior remains pending |
| Normal offline test workflow | TESTED | Default verify passes with database tags excluded |
| Production poller/claim/renewal/recovery/deadlines | PLANNED | Deliberately not enabled |
| Hosting replacement | PLANNED evaluation by owner | No provider choice made; existing policy unchanged |
| Razorpay/email/dashboard/cloud/Workflows | PLANNED | No code or infrastructure added |
| Verified functional MVP | IN PROGRESS | Requires real persistence, restart and end-to-end execution evidence |

No new demonstrated technical blocker. Provider choice/live authorization are planning gates; they do not invalidate completed offline work.

## 9. Outstanding database dependencies and next steps

Follow `docs/database/provider-verification-checklist.md`: provider/port/URL review; TLS on all datasource paths; separate roles and effective rights; reviewed migration/history; Hibernate/JSONB/native SQL; safe run-owned cleanup; transaction failures and duplicate races; HTTP restart persistence; then atomic capacity-aware claims, lease/recovery races and outage/restart tests. The current generic URL validator is deliberately still restricted to port 5432 and the existing verify-full URL form. No provider portability claim is made beyond retaining standard PostgreSQL interfaces/schema.

Recommended order: choose provider and approve isolated verification; verify persistence and current APIs; review claim/attempt/deadline contracts; separately authorize worker persistence/scheduling integration. Keep the established seven-phase order. Do not start external integrations or publish these changes without separate approval.

## 10. Practical learning checkpoints

1. Trace JobController.submit into JobSubmissionService and explain why response construction follows TransactionTemplate completion. Reproduce the commit-failure test; explain why 503 still leaves an unknown real commit outcome.
2. Compare normalized payloads and their fingerprints, then a conflicting request under one key. Explain why no-key submissions deliberately cannot be deduplicated.
3. Trace a filtered page request through the fixed sort and safe mapping. Explain why entities/payloads/raw last_error are not returned.
4. Trace transient attempt 1 then successful attempt 2 through coordinator/registry/RetryPolicy. Identify that no retry has actually been scheduled or saved.
5. Run the reservation tests and explain why closing a running reservation cannot free its slot, and why dispatch rejection must be handled after a durable claim in the future.
6. Explain exact-boundary expiry and why the advisory Java check cannot replace a conditional SQL update under concurrency.
7. Identify both excluded database test classes and explain how test selection, the acknowledgment property and actual user authorization differ.
8. Before live work, be able to explain every mutation and cleanup statement in JobPersistenceIT and the data it is allowed to delete.
