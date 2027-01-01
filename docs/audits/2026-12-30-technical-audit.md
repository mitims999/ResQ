# ResQ: comprehensive technical audit and ownership guide

**Audit date:** 30 December 2026 (Asia/Calcutta)
**Repository baseline:** `c932fa1`, branch `main`
**Audit type:** source review, documentation reconciliation, authorized offline verification. No implementation changes.

## Executive summary

ResQ intends to accept background work durably, execute registered Java handlers, retry temporary failures, and explain execution and recovery through persisted history. That is a useful engineering problem. Today it is **a foundation and persistence prototype, not a functional background-job MVP**.

There are 21 main Java files and 14 test Java files. Existing components calculate legal lifecycle transitions and retry delays, validate report payloads, dispatch a simulated handler, define safe API error contracts, and perform a manually invoked read-only JDBC diagnostic. A V1 migration, two entities and two repositories exist, but their PostgreSQL behavior has not been demonstrated. There is no production job controller, submission/query service, poller, executor, claim implementation, lease renewal or recovery scanner.

**Audit-run evidence:** 166 offline test cases passed, zero failures/errors/skips, and executable packaging succeeded. These tests do not demonstrate a database-backed job lifecycle. Historical user evidence verifies JDBC authentication, certificate/hostname-verified TLS and `SELECT 1` for one manual run; it does not verify migrations, Hibernate mappings or durable jobs.

The strongest parts are small, understandable policy components, careful public error sanitization, explicit side-effect limitations, and a generally appropriate PostgreSQL-first architecture. The weakest part is the distance between extensive architecture documentation and an executable vertical slice. Documentation still contains contradictory current-status claims. Safety and test configuration also need attention before live verification.

**Immediate priority:** review and harden the isolated persistence-test procedure, then obtain explicit authorization to verify V1, role permissions, Hibernate mapping, native insertion and rollback against the intended isolated Supabase schema. Afterwards, implement and prove durable submission/query APIs before starting workers. Do not add another integration to compensate for the missing core.

## Contents

1. [Scope, evidence and Git state](#1-scope-evidence-and-git-state)
2. [Feature implementation matrix](#2-feature-implementation-matrix)
3. [Current and intended architecture](#3-current-and-intended-architecture)
4. [Findings and code quality](#4-findings-and-code-quality)
5. [Reliability guarantees](#5-reliability-guarantees)
6. [Database and API assessment](#6-database-and-api-assessment)
7. [Tests and verification](#7-tests-and-verification)
8. [Security assessment](#8-security-assessment)
9. [Technology choices](#9-technology-choices)
10. [Competition and useful differentiation](#10-competition-and-useful-differentiation)
11. [Progress assessment](#11-progress-assessment)
12. [Risk register and roadmap](#12-risk-register-and-roadmap)
13. [Ownership and learning plan](#13-ownership-and-learning-plan)
14. [Final verdict](#14-final-verdict)

## 1. Scope, evidence and Git state

### Evidence vocabulary

- **Observed:** present in inspected source/configuration or returned tool output.
- **Audit-tested:** exercised during this audit, within the stated scope.
- **Historical agent evidence:** recorded earlier; not silently treated as a new test.
- **User-reported evidence:** supplied manual result, not independently rerun here.
- **Recommendation/proposal:** a future change or design judgment, not an implemented feature.

Feature statuses follow the requested vocabulary: **TESTED**, **IMPLEMENTED**, **IN PROGRESS**, **PLANNED**, **MISSING**, **BLOCKED**. TESTED always names a scope. Approval pending is a gate, not a technical blocker. MISSING denotes an inadequately specified or absent requirement, not every future feature.

### Inspected material and exclusions

Reviewed all main Java classes, test classes, public configuration, POM, V1 SQL, role provisioning SQL, README, working instructions, project memory, primary specification, Member 1 proposal and daily record. Reviewed tracked-file inventory, available branches, commit summaries and recent changed-file sets. The repository has 49 tracked paths at baseline; no frontend manifest, frontend source, deployment descriptor, Dockerfile, CI workflow or cloud resource definition is present. `compose.yaml` is a labelled historical PostgreSQL container artifact.

No private environment/credential/certificate file was opened. No credentials were loaded, live database connection attempted, SQL executed, container/service started, software installed, Git content staged/committed/pushed, or infrastructure deployed. The offline build regenerated ignored artifacts under `target`. This report and the required memory entry are the only intended tracked-document changes.

Only `main`, `origin/main` and `origin/HEAD` were available locally, all at `c932fa1`. The working tree was clean at entry. No fetch was performed for this audit, so remote-tracking state is cached and is not a claim about the latest GitHub state or undiscovered branches.

Recent history:

| Commit | Meaning | What it does not prove |
|---|---|---|
| `a4b7d3d` | Java/job foundations and database diagnostics | A running engine |
| `ebdcee8` | Daily documentation workflow | Product functionality |
| `85306da` | Schema/persistence foundations across 18 paths | Successful PostgreSQL migration or API integration |
| `c932fa1` | Documentation status corrections | Runtime behavior |

Keep one commit per day if useful, but optimize for meaningful reviewed changes. A documentation commit is legitimate documentation work; a contribution streak is not a progress metric. Do not delete/re-add previously published folders to manufacture activity.

### Source reference convention

Paths below are relative to repository root; line numbers refer to `c932fa1`. `main/` abbreviates `src/main/java/com/example/resq/`, and `test/` abbreviates `src/test/java/com/example/resq/`. Full paths are supplied for configuration and SQL. Findings use file-and-line references so they remain independently checkable without trusting project memory.

## 2. Feature implementation matrix

Priority: **P0** prevents safe verification or the next meaningful vertical slice; **P1** required for the reliable engine; **P2** later approved product phase; **P3** optional expansion. This is sequencing, not a vulnerability score.

| Feature | Status | Evidence and source files | Remaining work | Priority |
|---|---|---|---|---|
| Java 25 / Boot / Maven build | TESTED, offline build | `pom.xml:6–22`; audit package succeeded | Independent environment reproduction; standardize test lifecycle | P0 |
| Application startup/HTTP health | IMPLEMENTED, current live startup unverified | `main/ResqApplication.java:10–19`; `application.yml:43–58` | Approved database-enabled startup and HTTP check; historical pre-database success is separate | P0 |
| Supported job type and lifecycle edges | TESTED, pure Java | `main/job/JobType.java:4`; `JobStatus.java:13–28`; 3 status tests | Enforce transitions atomically in persistence | P1 |
| Retry/backoff calculation | TESTED, pure Java | `main/retry/RetryPolicy.java:8–45`; 12 tests | Wire scheduling/classification; optional jitter later | P1 |
| Report payload validation | TESTED, Java and MVC harness | `main/execution/ReportPayload.java:10–25`; `ApiJsonConfig.java:15–19` | Request/body size policy and future job-specific payloads | P0 |
| Report generation | TESTED simulation only | `main/execution/GenerateReportHandler.java:7–40`; 7 tests | A real handler is a separate feature; no CSV file generated | P2 |
| Handler registry | TESTED, in-process dispatch | `main/execution/JobHandlerRegistry.java:16–55`; 10 tests | Engine/Spring assembly and generic failure contract | P1 |
| API DTO/error contracts | TESTED, MockMvc harness | `main/job/JobRequest.java`, `JobResponse.java`; `common/ApiExceptionHandler.java`; 37 cases | Wire to production controllers/services | P0 |
| Read-only JDBC check | TESTED offline + historical user manual run | `main/database/DatabaseConnectionCheck.java:18–100`; 86 diagnostic/routing cases | Current connectivity not rerun; no persistence guarantee | P0 |
| Strict startup URL policy | TESTED, synthetic configuration | `main/database/DatabaseUrlPolicy.java:15–30`; 6 cases | Safe normal-startup failure reporting; full datasource-path verification | P0 |
| Jobs/attempts SQL and roles | IMPLEMENTED, unexecuted | V1 SQL; `docs/database/provision-roles.sql` | Authorized syntax, privilege, schema and pooler-role verification | P0 |
| Entities and repositories | IMPLEMENTED, partial offline verification | `JobEntity`, `JobAttemptEntity`, both repositories; 2 metadata/wiring tests | PostgreSQL types, native SQL, transaction and grant checks | P0 |
| Durable submission and HTTP 202 | PLANNED | Member 1 proposal §§4–6; no production controller/service | Implement service transaction and controller; prove failed commit never reports success | P0 |
| Submission idempotency | IN PROGRESS, storage primitive only | V1:41 and `JobRepository.java:19–35` | Fingerprint, conflict handling, concurrent requests, contract tests | P0 |
| Job get/list/filter/page APIs | PLANNED | Repository supports `Pageable`/status; proposal §4 | Public endpoints, DTO pagination, input bounds, stable sort | P0 |
| Poller and bounded executor | PLANNED | Spec §§5,10; no scheduling/executor implementation | Capacity-aware dispatch, shutdown and overload behavior | P1 |
| Claim locking and fencing | PLANNED | Schema fields; spec §6 | Transactional claim SQL and guarded completion/renewal | P1 |
| Leases, crash recovery, deadlines | PLANNED; deadline detail incomplete | Spec §§6,19; no runtime components | Expiry, renewal, abandonment, interruption and race tests | P1 |
| Attempt history | IN PROGRESS, schema/read mapping only | `main/attempts/*`; V1:47–69 | Transactional creation/closure and history endpoint | P1 |
| Manual requeue/audit | PLANNED | `JobStatus` edge; lifetime counter; spec §§6,8 | Authorization, reason/actor audit, reset budget, abuse limits | P1 |
| Engine logs and metrics | PLANNED | Actuator dependency/config only | Job/attempt correlation, counters/timers, saturation/recovery metrics | P1 |
| API identity/permissions | PLANNED, no implementation | Spec §13; no security starter/filter chain | Secure non-local access and operator controls | P1 before exposure |
| Body limits, retention and privacy lifecycle | MISSING as concrete policy | Spec lists goals, no values/implementation | Define limits, retention/deletion/expiry semantics and tests | P1 |
| Razorpay event processing | PLANNED | Spec Phase 3; no provider code | Test Mode signature verification, event store/dedup, atomic job creation | P2 |
| Actual email delivery | PLANNED | Spec Phase 4; provider undecided | Provider contract, bounded timeouts, safe retry and dedup | P2 |
| React/TypeScript dashboard | PLANNED | Spec Phase 5; no frontend files | Build after reliable backend; authenticated actions | P2 |
| Cloud deployment/operations | PLANNED | Spec Phase 6; no cloud files | Service/cost decision, HTTPS, secrets, backup/restore and rollback | P2 |
| Google Cloud Workflows | PLANNED | Spec Phase 7 | Separate orchestration from ResQ retries; replay-safe job references | P2 |
| Concurrency/crash/outage/E2E tests | PLANNED | Failure matrix in spec; no such executable suite | Real PostgreSQL and subprocess/failure evidence | P1 |
| Performance benchmark | PLANNED | Spec §12, no measurements | Reproducible workload, latency/throughput/recovery/resource results | P1 portfolio |
| Supported automatic build/CI entry point | MISSING | No workflow/test profile; inherited defaults select legacy test | Separate offline and explicitly enabled hosted integration paths | P0 |
| Kafka/outbox, SaaS, SDK | PLANNED optional | Spec optional/historical sections | Validate need; defer | P3 |
| Legacy container suite | BLOCKED in current supported setup | `test/ResqApplicationTests.java:29–43`; historical Docker discovery failure | Retire from default selection through approved build work; do not install Docker to satisfy it | P0 workflow |

## 3. Current and intended architecture

### Current runtime

`ResqApplication` has two paths. With `--check-db`, it calls the diagnostic before Spring starts. That path validates protected inputs, opens one JDBC connection, requests a read-only transaction, checks exactly one `SELECT 1` result, rolls back and closes. Its public failures are fixed categories.

Without that flag, Boot builds its context, web server, JDBC pool, Flyway and JPA infrastructure. Flyway uses separate migration credentials and can apply V1; this is not a harmless health-only startup. The database schema must already exist. Entities/repositories are Spring-managed; the retry policy, registry and handler are plain Java components with no production caller.

MockMvc's `/__contract/*` controller exists only in test sources. It is not an application endpoint. There is no REST-to-service-to-repository path in main sources. Actuator health is the only configured application-facing HTTP capability, and current database-enabled startup/health remains unverified.

### Current architecture diagram

Green = tested in the named offline scope; amber = code exists but live behavior unverified; blue = planned; purple = audit proposal. A green policy box does not mean a working engine.

```mermaid
flowchart TB
    CLI["Java entry point"] --> Mode{"--check-db?"}
    Mode -->|yes| Check["JDBC diagnostic<br/>offline tests; historical manual SELECT 1"]
    Check -. "real check only with owner inputs" .-> DB[("Supabase PostgreSQL<br/>JDBC historically verified<br/>schema unverified")]
    Mode -->|no| Boot["Spring Boot context<br/>live startup unverified"]
    Boot --> Health["Actuator health<br/>restricted exposure"]
    Boot --> Flyway["Flyway V1<br/>migration credentials"]
    Boot --> JPA["Hibernate entities / repositories"]
    Flyway -. "may apply on startup" .-> DB
    JPA -. "native SQL / mapping unverified" .-> DB
    Harness["TEST ONLY MockMvc controller"] --> DTO["DTO binding / validation / safe errors"]
    Plain["Plain Java policy components<br/>no production execution caller"] --> Status["JobStatus / RetryPolicy"]
    Plain --> Registry["Handler registry"] --> Sim["Simulated report handler"]
    API["PLANNED production API + service"] -.-> JPA
    Worker["PLANNED poller / executor / recovery"] -.-> DB
    Fix["PROPOSED safer test cleanup<br/>explicit test lifecycle"]
    classDef tested fill:#dcfce7,stroke:#15803d,color:#111827;
    classDef unverified fill:#fef3c7,stroke:#b45309,color:#111827;
    classDef planned fill:#dbeafe,stroke:#1d4ed8,color:#111827;
    classDef proposed fill:#f3e8ff,stroke:#7e22ce,color:#111827;
    class Check,Harness,DTO,Status,Registry,Sim tested;
    class CLI,Mode,Boot,Health,Flyway,JPA,DB,Plain unverified;
    class API,Worker planned;
    class Fix proposed;
```

### Intended architecture and boundaries

Keep a modular monolith. The controller handles HTTP; a service validates semantics and defines transaction boundaries; PostgreSQL holds durable state. A short claim transaction locks eligible rows, advances claim/attempt counters and inserts an attempt. A bounded worker executes outside that transaction. Completion and recovery use conditional updates to reject stale owners. JPA is suitable for reads, while explicit SQL is appropriate for atomic queue coordination.

A **lease** is a time-limited durable claim. A **fencing version** identifies a particular claim generation: a worker from generation 4 cannot overwrite generation 5 when updates enforce the version. Neither mechanism stops an old worker from calling an external email API. That requires handler/provider idempotency, reconciliation, or explicitly accepting duplicate risk. PostgreSQL documents `SKIP LOCKED` as suitable for queue-like consumers, not a generally consistent query view; its presence alone would not implement a safe queue. See the [official locking reference](https://www.postgresql.org/docs/current/sql-select.html).

```mermaid
flowchart LR
    Client["Client / React dashboard"] --> Auth["Authentication / permissions / limits"]
    Auth --> API["Versioned REST controller"] --> Submit["Submission/query services"]
    Razor["Razorpay TEST webhook"] --> Verify["Raw-body signature validation"] --> Event["Atomic event dedup + job creation"]
    Event --> DB[("PostgreSQL<br/>jobs / attempts / events / operator audit")]
    Submit -->|"short durable transaction"| DB
    Poll["Capacity-aware scheduled poller"] --> Claim["Claim transaction<br/>SKIP LOCKED / lease / version<br/>attempt creation"] --> DB
    Claim --> Pool["Bounded executor<br/>outside database transaction"]
    Pool --> Registry["Existing registry / simulated handler<br/>future real handlers"]
    Registry --> Email["Email provider<br/>stable business operation key"]
    Pool --> Finish["Fenced outcome transaction"] --> DB
    Recovery["Lease renewal / expiry recovery"] --> DB
    Policy["Existing RetryPolicy"] --> Finish
    DB --> Views["Sanitized history / metrics / logs"] --> Client
    Workflows["Google Cloud Workflows<br/>cross-service orchestration only"] -->|"stable job IDs; replay-safe calls"| API
    Deploy["Google Cloud deployment<br/>HTTPS / secrets / limits / operations"] -. "hosts Java service" .-> API
    Proposal["PROPOSED recovery timeline<br/>safe replay preview"] -.-> Views
    classDef existing fill:#dcfce7,stroke:#15803d,color:#111827;
    classDef unverified fill:#fef3c7,stroke:#b45309,color:#111827;
    classDef planned fill:#dbeafe,stroke:#1d4ed8,color:#111827;
    classDef proposed fill:#f3e8ff,stroke:#7e22ce,color:#111827;
    class Registry,Policy existing;
    class DB unverified;
    class Client,Auth,API,Submit,Razor,Verify,Event,Poll,Claim,Pool,Email,Finish,Recovery,Views,Workflows,Deploy planned;
    class Proposal proposed;
```

### Intended sequence: not an implemented request flow

```mermaid
sequenceDiagram
    participant C as Client
    participant A as PLANNED API/service
    participant D as UNVERIFIED PostgreSQL schema
    participant P as PLANNED claim coordinator
    participant W as PLANNED worker
    participant H as TESTED simulated handler
    participant R as PLANNED recovery
    rect rgb(219,234,254)
      C->>A: Submit validated request + optional key
      A->>D: BEGIN; insert or find duplicate; compare fingerprint
      D-->>A: COMMIT succeeds
      A-->>C: 202 + stable job ID
      Note over A,D: Unknown commit outcome must not be reported as known success
      P->>D: Short transaction: claim + lease/version + attempt row
      D-->>P: COMMIT; claim generation n
      P->>W: Dispatch within available capacity
    end
    rect rgb(220,252,231)
      W->>H: Execute one typed attempt
      H-->>W: Simulated result or typed failure
      Note over W,H: Only handler/policy behavior is tested today; no running worker
    end
    rect rgb(219,234,254)
      W->>D: Guarded outcome/attempt update for generation n
      alt Current claim satisfies ownership and expiry policy
        D-->>W: Update committed; COMPLETED / RETRY_WAIT / DEAD
      else Lost or expired claim
        D-->>W: Reject stale outcome
      end
      opt Worker crashes before outcome
        R->>D: Find expired lease; atomically abandon attempt and retry/dead
        Note over R,D: Recovery and completion must have one transactional winner
      end
      C->>A: Query job/history
      A->>D: Read snapshot
      A-->>C: Sanitized status/attempts
    end
    rect rgb(243,232,255)
      Note over C,R: PROPOSED: replay preview explains side-effect uncertainty before operator action
    end
```

## 4. Findings and code quality

Severity is contextual: **High** risks destructive testing, invalid release claims or missing core acceptance; **Medium** creates credible failure/maintenance/security gaps; **Low** is limited cleanup. Missing future features are distinguished from defects in existing code.

| ID | Severity/type | Location at baseline | Evidence, consequence and recommended action |
|---|---|---|---|
| F01 | High, functional gap | `test/job/JobApiContractTests.java:209–217,225–246`; main-source inventory | The contract harness explicitly expects `/api/v1/jobs` to be absent; only a test controller exists. No usable job service/API/engine exists. Complete a durable submit/get vertical slice before advertising a job-processing MVP. This is incomplete scope, not a broken implemented endpoint. |
| F02 | High, test data safety | `test/database/JobPersistenceIT.java:77–84,102–109` | Cleanup deletes **all** rows from both test tables. Dedicated roles/schema reduce scope but do not isolate developers or parallel runs in that schema. Fixed keys and global row counts also collide. Before live execution, require exclusive disposable ownership or use per-run data identifiers and targeted cleanup; explicitly agree retained schema/history and cleanup scope. Do not run this test against a shared populated test schema. |
| F03 | High, test/release workflow | `pom.xml:60–78`; `test/ResqApplicationTests.java:29–43`; `JobPersistenceIT.java:27–34` | Default test discovery still includes the Docker-dependent `*Tests` class. `*IT` is not wired through a configured Failsafe execution. Thus ordinary `mvn verify` is not the supported offline test path and does not automatically establish hosted persistence coverage. Define an offline default and an explicitly enabled live integration lifecycle; visibly report unexecuted integration checks. No default full-suite run was attempted here. |
| F04 | High, verification gap | `main/job/JobRepository.java:19–33`; V1:4–73; `test/database/RepositoryWiringTests.java:15–22` | Native insert, JSONB conversion, schema substitution, constraints, grants and Hibernate validation have not been exercised against PostgreSQL. The wiring test deliberately disables migrations, validation and JDBC metadata. Verify these against the authorized isolated target before building services on an assumed working foundation. SQL correctness is unverified, not proven broken. |
| F05 | Medium, future transaction contract | `docs/proposals/member1-persistence-and-job-api.md:126–128,144` | “Service returned, therefore committed” holds for an externally proxied service owning the outer transaction. A webhook calling the same service inside its transaction has not committed when the inner method returns. Document propagation and the outer response boundary; test rollback and commit-failure paths. Do not use a separate `REQUIRES_NEW` job transaction for atomic event+job creation. This is a proposal risk, not an observed runtime bug. |
| F06 | Medium, test discrimination | `test/database/JobPersistenceIT.java:122–136` | All invalid-write/privilege checks accept any `DataAccessException`. A missing UPDATE privilege or unrelated SQL error can make a constraint case appear to pass. Add positive authorized UPDATE/INSERT checks and verify the intended SQLState/constraint for each rejection. Confirm app-role DDL/delete denial separately. |
| F07 | Medium, configuration/log privacy | `main/database/DatabaseConnectionCheck.java:45–49`; `DatabaseUrlPolicy.java:18–28`; `application.yml:29–40` | Malformed URI errors retain an input-bearing cause. The CLI prints only fixed messages, but normal Spring startup uses this validator without the CLI catch and may log causes. Flyway's separate datasource also does not inherit all Hikari timeouts/error-detail suppression. Test normal-startup failure output with synthetic sensitive markers; apply a consistent sanitized startup/log policy and bounded migration connection behavior. No real secret leakage was observed or induced. |
| F08 | Medium, security exposure gate | `application.yml:43–58`; `pom.xml:24–69` | Loopback defaults and restricted Actuator reduce exposure; there is no authentication/authorization, endpoint rate policy or application body limit. `SERVER_ADDRESS` can expose the service. Keep local access until controls are implemented and tested. This is a deployment prerequisite, not evidence of an active remote exploit. |
| F09 | Medium, persistence boundary | `main/job/JobEntity.java:15–20`; `JobRepository.java:13`; `attempts/JobAttemptRepository.java:8` | Entities are described as read views, but extending `JpaRepository` exposes save/delete and bulk operations. No `@Version` or enforced custom fencing exists. Getter-only entities help avoid casual mutation but do not constrain repository APIs. Prefer a deliberately narrow repository surface when building the engine; use explicit guarded updates and persistence-context rules. Current callers do not demonstrate a stale-write defect. |
| F10 | Medium, schema/audit-policy gap | V1:47–66; `main/attempts/JobAttemptEntity.java:43–51` | Attempt error text is unbounded and lacks an implemented sanitization/retention path; finish-before-start and outcome/duration completeness are not fully constrained. `updated_at` is not automatic. Establish service invariants and selected database checks; ensure each transition updates timestamps and closes attempts atomically. Absence of a job-type SQL CHECK is intentional in the proposal, so Java-side type validation is essential. |
| F11 | Medium, documentation drift | `README.md:51,317–321`; spec:120–121,496,542,820–829; `CODEX.md:68` | README calls storage unstarted and 158 tests latest despite its Batch 1 notice; spec still says no SQL migrations and no connectivity in places. CODEX current summary retains an older latest-test sentence. The lifetime counter's approved departure is not incorporated into the primary data-model table. Reconcile current summaries and approval state while preserving dated history. Today's earlier documentation fix did not eliminate all contradictions. |
| F12 | Low, handler extension seam | `main/execution/GenerateReportHandler.java:43–52`; `JobRequest.java:7–9`; `common/ApiExceptionHandler.java:39–51` | Generic worker classification would depend on report-specific nested exceptions; request payload/error mapping is report-specific despite a generic registry. Fine for one supported type, but define shared failure types and a modest type-to-payload contract when adding the second handler. Do not build a plugin framework now. |
| F13 | Low, operational diagnosis | `main/common/ApiExceptionHandler.java:67–71` | Unexpected exceptions are safely hidden from callers but no internal sanitized correlation/diagnostic event is recorded here. This makes future service failures hard to investigate. Add error IDs, safe categories and controlled logging without raw request/exception secrets; avoid merely printing stack traces. |
| F14 | Low, deployment privilege separation | `application.yml:29–40`; `docs/database/provision-roles.sql:13–26` | Distinct database roles are good, but the normal Java process still receives migration credentials at startup. Separate migration execution from long-running runtime credentials at deployment time; review role inheritance and PUBLIC grants on the real target. Do not claim least privilege from GRANT statements alone. |

### Overall maintainability judgment

The main code is compact (998 Java source lines), and the small immutable records/policies are readable. Registry registration is a defensible abstraction: it isolates dispatch and rejects duplicate handler identities. Constructor validation prevents invalid report values even outside HTTP. The retry arithmetic carefully caps doubling before overflow; boundary tests are useful, not evidence of overengineering by themselves.

The current architecture has more *planned* complexity than implemented complexity. Most classes do not violate SOLID in a material way. The coupling worth fixing is generic failure handling tied to a particular report handler, and the risk of exposing unrestricted repository operations to a future engine. No need to introduce interfaces for every service or reorganize packages solely for aesthetics.

JPA/Flyway dependencies now have concrete consumers. Testcontainers dependencies are legacy-only; their continued default discoverability is the problem, not an urgent need to rewrite the stack. Actuator is used for health; there are no job-specific metrics. No evidence supports describing every unused-yet policy as dead code to delete: these are small foundations awaiting the approved integration step.

AI authorship cannot be reliably determined from code style. The observable warning signs are duplicated “current” narratives, broad implementation plans, weak vertical integration and tests whose counts can sound more impressive than their scope. Judge behavior and ownership, not whether a comment sounds generated.

## 5. Reliability guarantees

**ResQ currently demonstrates no end-to-end job delivery or execution guarantee.** Calling it at-least-once today would overstate implementation. At-least-once is a future target contingent on durable acceptance, recovery, retention and functioning infrastructure.

| Failure/scenario | Demonstrated now | Required design and proof |
|---|---|---|
| Duplicate submissions | Unique-index/insert code exists, unexecuted | Same-key semantic fingerprint, conflict response, concurrent commit/rollback races |
| Concurrent workers | No workers/claim query | Atomic claim transaction; only one current claim generation; two-worker real-DB test |
| Process restart | No job restart test | Commit job, terminate process, query/process from new process |
| Worker crash | No execution/recovery | Expiring leases and atomic abandoned-attempt closure; kill-process test |
| Slow/stale worker | Only schema fields | Conditional owner/version/status updates and explicit expiry policy; stale completion/renewal race |
| Database outage | Diagnostic categorizes synthetic failures | Bound request/transaction times, stop new claims, avoid invented success and retry storms |
| Temporary/permanent handler error | Simulated handler and pure policy tests | Persistent attempt closure, classification, RETRY_WAIT/DEAD transition and due-time scheduling |
| Exhaustion | Policy returns empty delay at budget | Atomic increment per started claim; recovery consumes budget; exactly bounded starts across retries |
| Expired lease | Nothing running | Database-time eligibility, renewal cutoff, recovery/finish serialization and ownership checks |
| Executor saturation | No executor | Reserve capacity before claim, bound queues, handle rejected dispatch and shutdown |
| Ambiguous commit | Recognized in proposal only | Safe repeated submission using stable key; return uncertain failure, not false acceptance |
| External effect succeeds, DB outcome fails | No external effect | Stable provider/business key or reconciliation; explicitly document irreducible uncertainty |
| High volume | No benchmark | Connection budget includes poller, API, renewal, recovery and migrations; queue age/DB load measurements |

Lock transactions must be short. Holding a row lock while sending email turns a slow provider into database contention. After native updates, a previously loaded JPA entity may be stale; clear/refresh or deliberately separate the read and native-write paths. Schema constraints validate row shape, not the legality or ownership of an entire lifecycle transition.

Fencing protects ResQ state, not arbitrary provider state. A lease can expire while a worker is paused rather than dead; two physical executions may overlap across claim generations. “Exactly once everywhere” is not a defensible objective. A strong target is durable acceptance, bounded attempts, one current claim, stale-state rejection and documented idempotent effects under stated conditions.

## 6. Database and API assessment

### Schema

The V1 design has sensible foundations: UUID job keys, JSONB payload objects, timezone-aware timestamps, explicit state/counters, paired idempotency fields, optional leases, unique per-job attempt numbers, foreign keys and polling/expiry indexes. The leading `job_id` in the unique attempt index also supports per-job lookups; a redundant separate index is not automatically needed.

The `lifetime_attempts` addition is recorded as user-approved and solves a real distinction: a manual requeue may reset its retry budget while lifetime attempt numbering must continue. Its absence from the primary specification table is documentation debt, not permission to remove the approved column.

V1 has no automatic state machine, timestamp-update trigger or fencing enforcement. These are service/query responsibilities. No enum-level database constraint for job type is intentional for extensibility; inserting an unknown type directly could make enum materialization fail. The future service must validate it. Optional keys mean no-key submissions are deliberately not deduplicated.

List indexes correspond to the proposed sort. Whether they are sufficient or excessive depends on actual query plans and workload; no `EXPLAIN`, row-volume experiment or storage measurement was performed. Do not invent performance conclusions from their presence.

### Native SQL and idempotency

`insertIfAbsent` is parameterized and targets the partial unique index with `ON CONFLICT ... DO NOTHING`. This avoids relying on process-local locks and can preserve a transaction when a key is already taken. But zero inserted rows is not an API decision: the service must read the existing job, compare its fingerprint and return the documented duplicate or conflict result. PostgreSQL concurrency/isolation behavior, rollback of the competing insert, and stable IDs still need real tests.

The caller owns the transaction; `@Modifying` alone is not a substitute for a submission service transaction. Define/read-test the chosen isolation level rather than relying on undocumented assumptions; PostgreSQL describes visibility differences and concurrent `ON CONFLICT` behavior in its [transaction isolation reference](https://www.postgresql.org/docs/current/transaction-iso.html). A direct proxied service call and a call participating in an outer webhook transaction have different commit boundaries (F05). Spring documents how REQUIRED scopes share an outer physical transaction in its [propagation reference](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-propagation.html).

### Flyway and roles

Flyway is enabled, schema creation is disabled, Hibernate validates rather than creates, and clean is disabled. This is a reasonable schema ownership model. Provisioning is a one-time owner operation, not an idempotent repeatedly runnable setup script: rerunning CREATE ROLE/SCHEMA can fail. Its role/password, custom-role Session Pooler behavior and grants have not been tested. No passwords are embedded in the script.

The app role is granted SELECT/INSERT/UPDATE and sequence usage, not DELETE/DDL. Actual effective rights can also come from role membership, ownership and PUBLIC privileges, none inspected in the live database. The normal app process still has Flyway owner credentials; role separation becomes stronger when migrations execute separately during a future deployment step.

Applied migrations must be immutable. Whether V1 has ever been applied outside reported evidence is unknown; confirm with the owner before editing its contents. A report is not authorization to execute V1 or provisioning SQL.

### Endpoint availability

| Endpoint | Current implementation |
|---|---|
| `/actuator/health` | Configured through Actuator; current live startup unverified |
| `POST /api/v1/jobs` | Absent; test slice explicitly expects 404 |
| `GET /api/v1/jobs/{id}` | Absent |
| `GET /api/v1/jobs` | Absent; repository pagination is not an HTTP API |
| `GET /api/v1/jobs/{id}/attempts` | Absent |
| `POST /api/v1/jobs/{id}/retry` | Absent |
| `/__contract/*` | Test harness only, not packaged as main application controllers |
| Payment webhooks / email routes | Absent |

The proposed page shape and maximum size 100 are plans, not enforced controls. API error advice preserves MVC status/header behavior and suppresses arbitrary exception text, which is good. 404/409/503 business mappings do not yet exist. There is no service mapping persisted entities into `JobResponse`.

**Conclusion:** the database and API layers currently exist as separate foundations, not an integrated feature.

## 7. Tests and verification

### Executed in this audit

```text
Bundled Maven 3.9.16, existing Java 25 environment
mvn -o -B -ntp "-Dtest=*Tests,!ResqApplicationTests" package
Exit: 0; BUILD SUCCESS; 22.033 seconds
166 tests; 0 failures; 0 errors; 0 skipped
```

The equivalent actual executable was the existing IntelliJ-bundled Maven path documented in README. `-o` prevented dependency downloads. No installation or dependency declaration change was made. The executable JAR was repackaged. This was an incremental package run, not a new clean-target migration or independent environment reproduction.

Evidence: `target/audit-2026-12-30-offline.log`, current XML reports under `target/surefire-reports`. Those reports are generated evidence, not committed source; no coverage tool was run and no coverage percentage is claimed.

| Scope/class group | Cases | What passes prove | What they do not prove |
|---|---:|---|---|
| JobStatus | 3 | Every enum-edge pair checked; null and sample paths | Transactional state enforcement |
| RetryPolicy | 12 | Caps, budgets, precision, overflow boundaries | Retry execution/timing under load |
| ReportPayload | 3 | Normalization and constructor rules | Request transport/body limits |
| GenerateReportHandler | 7 | Deterministic simulated one-attempt behavior | Actual report generation/external effects |
| Handler registry | 10 | Registration and typed dispatch | Worker discovery or distributed execution |
| MVC contracts | 37 | Binding, JSON shape, safe error/status/header behavior | Production endpoints, acceptance or storage |
| JDBC check | 40 | URL/options, mocked query/rollback/closure, offline driver discovery | Actual connection/TLS/provider behavior |
| Failure classifier | 45 | Synthetic exception categorization, chains/cycles, safe public messages | Root cause of any real production failure |
| Diagnostic dispatch | 1 | Mocked diagnostic branch bypasses Spring | An actual diagnostic launch with private inputs |
| Startup URL policy | 6 | Synthetic configuration accepts/rejects URL forms | Every runtime datasource override or log-safety path |
| Entity/SQL column-name check | 1 | Column-name sets align with parsed SQL text | SQL grammar, types, indexes, grants, constraints |
| Repository wiring | 1 | Context can create repositories with metadata/migration/validation disabled | Any repository query executes successfully |
| **Total** | **166** | **Named offline scope above** | **No end-to-end queue guarantee** |

Ninety-two cases concern diagnostics, routing and URL policy. Seventy-two concern domain/handler/MVC contracts; two concern mapping/wiring. Test counts are not feature-completion percentages. Parameterized cases increase counts appropriately, but the breadth remains narrower than the number suggests.

### Not executed

- `JobPersistenceIT`: 12 intended invocations (four ordinary tests plus eight parameter cases), not selected. It writes/deletes rows and needs explicit live authorization. Even if passing, it does not test a process restart or simultaneous submissions/workers.
- `ResqApplicationTests`: legacy container class with two test methods, explicitly excluded. Its historical Docker failure does not mean two assertions failed; setup failed before them. New URL/schema requirements also make its old fixture incompatible without redesign.
- No live normal startup, current HTTP health, concurrency, crash, outage, high-volume, webhook, email, dashboard or deployment test.
- No vulnerability database scan, dependency audit, penetration test, cloud review, benchmark or performance comparison.

Do not add more mocks to “prove” lock semantics. After addressing F02/F06, the highest-value evidence is real isolated PostgreSQL migration/transaction behavior, then an HTTP submit/get/restart test. The wiring and column-name checks are useful smoke checks, but weak substitutes for that evidence.

## 8. Security assessment

Positive observed controls: loopback binding by default, only health exposed in Actuator, hidden health details, credential-free tracked template, environment-file ignores, fixed diagnostic messages, bound diagnostic query/connection times, `verify-full`, no arbitrary class/shell execution from payloads, strict enum/scalar binding and parameterized insert values.

The URL policy is deliberately narrower than general JDBC: explicit port 5432, simple database path, no embedded credentials/fragments, only the exact verify-full query option. This fits the selected connection mode. It is an intentional portability limitation, not a universally secure URL parser for every PostgreSQL deployment. Do not relax it casually or mistake URL validation for proof of the actual certificate chain.

Current credential protection is a development convention, not a deployed secret-management system. Private stores were not inspected. No full repository-history secret scan was performed; absence of obvious secrets in reviewed public source is not a universal guarantee.

SQL values are parameterized. Flyway's `${appRole}` is textual identifier substitution from deployment configuration, not an HTTP request; control and validate it as trusted migration configuration. There is no observed user-controlled SQL-concatenation path. Do not describe a confirmed SQL injection vulnerability without such a path.

TLS settings are strong for the diagnostic/Hikari path: pgJDBC's [SSL documentation](https://jdbc.postgresql.org/documentation/ssl/) distinguishes certificate trust and hostname verification under verify-full. Separate Flyway connections require their own effective settings; the URL verify-full requirement helps preserve verification there, but timeout, factory and logging properties are not all shared. Synthetic tests check properties, not actual TLS. No certificate or hostname bypass was found in the inspected code.

Authentication, authorization, body limits, request throttling, actor audit, PII retention/redaction, deployment HTTPS and secret rotation remain future work. These become urgent before non-local exposure. Webhook signatures are not “missing validation in an existing webhook”; no webhook exists. The later implementation must validate the exact received bytes using the provider's established protocol and keep Test Mode only.

Expected public API errors should remain sanitized. Startup/JPA/Flyway/provider failure logs need a separate safe policy; a safe controller response alone does not protect logs. A failed commit may leave an unknown result; expose an appropriate safe failure without pretending the operation definitely did or did not persist.

## 9. Technology choices

| Technology | Fit and reason | Cost/tradeoff | Recommendation / simpler option |
|---|---|---|---|
| Java 25 | Typed domain model and concurrency/runtime foundation; approved target | Version-specific deployment/tooling compatibility | Retain; verify exact runtime in each environment, no unsolicited downgrade |
| Spring Boot 4.1.2 / MVC | HTTP, configuration, dependency injection and transactions | Hidden lifecycle/auto-configuration can obscure behavior for a learner | Retain managed versions; learn startup order and transaction proxies |
| Maven | Reproducible dependency/build lifecycle | Current test selection depends on a special command; no wrapper/CI | Fix lifecycle clarity, optionally add a wrapper in a separately approved batch |
| Jakarta Validation / Jackson 3 | Typed binding plus top-level and constructor validation | Constructor failures need deliberate error mapping; one payload type today | Retain; avoid duplicate validation layers and premature polymorphism |
| Supabase PostgreSQL | Hosted transactional state, constraints and future queue locking | Remote latency, permissions, pooler behavior, connection/plan limits | Fits current setup; verify rather than substitute another database. No plan pricing/quotas certified here |
| JPA/Hibernate | Convenient read mapping/repository queries | Persistence-context staleness and native SQL interactions | Retain approved hybrid; explicit SQL for coordination. JDBC-only could be simpler for a queue but does not justify a rewrite now |
| Flyway | Auditable schema evolution and ownership | Migration credentials/history/upgrade procedure must be understood | Retain; separate deploy-time migration privileges later |
| Scheduling + bounded Java executors | Sufficient initial polling/worker mechanism | Must engineer capacity, shutdown, deadlines and recovery | Implement approved design; virtual threads alone do not bound provider or DB load |
| Actuator / Micrometer | Health and later operational signals | Dependency presence is not meaningful job telemetry | Keep; add only metrics tied to actual operational questions |
| JUnit / Mockito / MockMvc | Fast policy/contract feedback | Easy to overinterpret mocks as system proof | Keep and complement with explicit real-DB evidence |
| Testcontainers / Compose | Historical local PostgreSQL tooling | Not supported by the current environment; default test friction | Preserve labelled history; isolate/remove inactive executable defaults only in approved work |
| Razorpay Test Mode | Concrete event-driven demonstration | Signatures, redelivery, ordering and transaction integration add scope | Keep as later use case, not a core queue dependency |
| Email provider | Real side effects demonstrate practical retry limits | Uncertain outcomes, privacy, cost and quotas | Choose later based on dedup/timeouts/sandbox needs; provider undecided |
| React + TypeScript | Useful operator views | Separate frontend toolchain and access-control burden | Delay until API/engine stable; curl and a simple documented demo suffice initially |
| Google Cloud deployment | Hosted demonstration and operations learning | Service lifecycle, secrets, connectivity, costs and rollout decisions | Delay and review costs. Any scale-to-zero/request-driven service choice must explicitly support the chosen polling/worker lifecycle |
| Google Cloud Workflows | Cross-service orchestration | Another durable/retrying system and ownership boundary | Final optional-to-core-MVP phase; use stable job IDs, not duplicate business execution |
| Kafka/Redis/Kubernetes | No demonstrated current need | Adds coordination and operational systems before a working core | Postpone; PostgreSQL-first is the simpler current design |

This is a suitability assessment, not a dependency vulnerability certification or a verified claim about future cloud pricing/support.

## 10. Competition and useful differentiation

The comparison uses official documentation consulted during the audit; it is not a benchmark or a license/pricing comparison.

| Alternative | Relevant established capability | Implication for ResQ |
|---|---|---|
| JobRunr | Persistent JVM jobs, automatic retries, distributed processing and dashboard; integrates as a library | Closest overlap. Queues, retry history and a dashboard are not novel differentiators. See [official introduction](https://www.jobrunr.io/en/documentation/). |
| Temporal | Durable execution platform for workflows that resume after infrastructure failures | Broader orchestration problem. Competing on general workflows would greatly expand scope. See [official documentation](https://docs.temporal.io/). |
| Quartz | JDBC-backed clustering, load balancing and configured job recovery | Mature scheduling/coordination already exists. Scheduling itself is not innovation. See [official clustering tutorial](https://www.quartz-scheduler.org/documentation/quartz-2.3.0/tutorials/tutorial-lesson-11.html). |
| Spring Batch | Job/step/item processing, retry, parallelism, testing and observability abstractions | Stronger fit for structured batch/data processing than a small REST job queue. See [official reference](https://docs.spring.io/spring-batch/reference/). |

ResQ has not shown superior reliability, throughput, simplicity, adoption or economics. No industry-first claim is supported. Its immediate value is learning and demonstrating the internals those tools otherwise hide. Potential software usefulness depends on an independent developer successfully integrating a supported business handler and operating it without the author.

Useful differentiation is a hypothesis around **explaining failure and safe recovery**, not more infrastructure logos:

| Enhancement | Value | When / qualification |
|---|---|---|
| Explicit retry audit trail | Explains why and when an attempt was retried | Core attempt history first; budgets, classification and operator reason are valuable |
| Failure timeline | Shows claims, renewal, expiry, abandoned attempts and next retry | After reliable event/history persistence; dashboards/history already exist elsewhere |
| Failure fingerprinting/grouping | Groups a dependency incident without copying raw secret-bearing exceptions | Small later portfolio feature; normalized categories and redaction first |
| Safe replay preview | Shows job type, replay count, side-effect uncertainty and required approval | After audited manual requeue; do not claim it proves replay is safe |
| Dependency outage detection | Can limit pointless retries and protect capacity | After fixed retry behavior and measurements; circuit-breaker behavior is established, not novel |
| Adaptive retries | May react to rate limits or outage state | Postpone until a measurable problem; deterministic capped backoff is easier to debug |
| Failure-injection/recovery demo | Directly proves engineering understanding and limitations | Highest-value portfolio work after the engine; keep reproducible assertions |

Commercial limits include no validated customer problem, no adoption, a weak integration story beyond registered in-process handlers, and no operating/security/support evidence. A hosted SaaS would require tenant boundaries, service operations, billing/support and a reason to choose it over mature alternatives. None should be inferred from a well-written proposal.

## 11. Progress assessment

No percentages or numerical ratings are assigned: no defensible denominator or stable effort weighting exists. A migration file, a verified migration and a reliable submission service are different milestones.

| Area | Assessment and completion gate |
|---|---|
| Backend foundation | Substantial small-component foundation; current live Boot startup still unverified |
| Database/persistence | Batch 1 code exists; actual migrations, mapping, grants and native writes unverified |
| REST APIs | Contracts only; production submit/get/list not implemented |
| Execution engine | Not implemented; pure registry/policy components are inputs to it |
| Reliability/fault tolerance | Failure model documented, local calculations tested; distributed guarantees unproven |
| Testing | Good isolated checks, weak system evidence; no standard supported full lifecycle/CI |
| Security | Useful local safeguards; non-local identity, privacy and operations work outstanding |
| External integrations | Plans only |
| Frontend | Plans only |
| Deployment | Plans only; historical Compose is not current deployment |
| Functional MVP | Not achieved: cannot submit and execute a durable job end to end |
| Production readiness | Not established: core, operations, security and recovery gates remain |

The most accurate stage description is **pre-MVP, Phase 1 persistence foundations implemented with live verification pending**.

## 12. Risk register and roadmap

### Risk register

| Risk | Present exposure / impact | Control and owner |
|---|---|---|
| Live-test cleanup destroys another test run's data | Concrete full-schema table deletion in test code | Member 1: exclusive disposable scope or per-run targeted cleanup before live run |
| Green offline tests treated as durable-system proof | 166 passes cover no real SQL | Owner/all: evidence labels and real-DB acceptance gates |
| Duplicate or conflicting accepted jobs | No submission service | Member 1: keyed requests, normalized fingerprints, unique-index race tests |
| Claimed jobs stuck or stale owner overwrites state | Engine not built | Member 2: short claims, leases, fencing and recovery races |
| Saturation consumes all DB/provider capacity | Pool max 3; worker budget not designed | Member 2: bounded dispatch/renewal/recovery budget and measured load |
| Repeated external effects after crash | Future provider integration | Members 2–3: stable operation IDs, provider dedup/reconciliation, uncertainty tests |
| Owner credentials accessible to runtime | Current Flyway startup model | Member 5 with Member 1: deploy-time migration separation and privilege checks |
| Accidental network exposure without identity controls | Bind address overridable, no security layer | Members 4–5: authenticated routes/actions before exposure |
| Contradictory documentation directs wrong next step | Observed across current summaries | Each owner: one concise current status with dated evidence; archive historical prose |
| Scope grows faster than working software | Seven phases and optional platforms before MVP | Owner: phase exits, explicit approval, postpone additions |

### Dependency-aware implementation plan

Estimates below are **planning assumptions**, not historical velocity or commitments: focused developer-hours including tests/docs/review, for someone reasonably familiar with Spring. Learning, hosted permissions and defects can expand them considerably. They replace no approved scope and authorize no implementation, live operation or architecture change.

| Phase / classification | Tasks | Prerequisites | Deliverable / acceptance criteria | Difficulty / effort | Priority / owner |
|---|---|---|---|---|---|
| 0: verification safety, MVP enabler | F02/F03/F06; clarify scopes; reconcile current status | Approval for focused changes; agreement on isolated cleanup | Safe offline entry point; live test explicitly enabled; intended constraints and positive privileges distinguishable | Medium, 6–12 h | P0, Member 1; build review by 5 |
| 1A: persistence, MVP | Review roles/V1; authorized isolated migration/JPA/native insert/rollback | Explicit live authorization and privately configured inputs | SQL applies; mapped types valid; insert/read/rollback work; app lacks delete/DDL; sanitized reported evidence | Medium–high, 8–20 h | P0, Member 1 |
| 1B: APIs/idempotency, MVP | Submission service, commit boundary, fingerprint, POST, GET/list/filter/page/errors | 1A; approved API contract | Same key/same content returns same job, different content conflicts; race creates one job; failed commit never yields acceptance; process restart retrieval | High, 18–35 h | P0, Member 1 |
| 2A: reliable engine, MVP | Shared failure contract, bounded poll/claim/dispatch, attempt writes, retry/outcomes | Phase 1 exit; agreed attempt/claim contracts | Success, transient retry, permanent/exhausted DEAD; atomic attempt accounting, no long handler transaction | High, 25–45 h | P1, Member 2 |
| 2B: recovery and evidence, strong portfolio/core safety | Renewal/expiry/fencing, hung-task policy, requeue audit, metrics, crash/concurrency/outage tests | 2A; isolated failure scope | Two-instance claims; kill/restart recovery; stale result rejected; saturation bounded; reproducible measured demo | Very high, 25–50 h | P1, Member 2; review by all |
| 3: payments, later use case | Razorpay Test Mode event validation/dedup/ordering/atomic job creation | Proven Phase 2; approved test events and integration scope | Valid/invalid/replayed events tested; no duplicate logical job on redelivery; safe acknowledgment after outer commit | High, 12–24 h | P2, Member 3 |
| 4: email, later use case | Choose provider; real handler/timeouts/classification/dedup | Phase 3; provider/cost approval; controlled recipients | Authorized delivery; retry/error/uncertain-result tests; no real payments or sensitive payload leaks | Medium–high, 12–24 h | P2, Member 3 |
| 5: dashboard, usability | React/TypeScript views, attempt timeline, protected operator controls | Stable APIs/history/metrics, Phases 1–4 exits per existing order | Independent operator inspects/retries with permissions; sanitization and UI/API tests | Medium–high, 20–40 h | P2, Member 4 |
| 6: deployment, production requirements | Select service/cost; identity/HTTPS/secrets; migration/runtime separation; logs, limits, restore/rollout | Backend proven, explicit provider/cost approval; security review | Authorized hosted smoke/restart tests; worker lifecycle supported; no public unsafe operator route; recovery runbook exercised | High, 20–45 h | P2, Member 5 |
| 7: Workflows, optional to core MVP | Cross-service workflow with stable job references and separate retry ownership | Phase 6; meaningful use case and approval | Workflow replay/retry does not resubmit the same business effect; limitations documented | High, 10–24 h | P2, Member 5 |

Tests, documentation, security and mentoring accompany every phase; they are not outsourced entirely to Member 5. Keep the approved phase order. In parallel, members may review schemas/API/failure contracts, design acceptance tests, and prepare plans. Later-phase implementation must not begin solely because another member is waiting. Coordinate migration versions through Member 1 and reviews through a single integrator; shared schema/protocol decisions need explicit agreement.

**MVP boundary:** durable submission/query plus bounded execution/retry/attempt persistence. Reliability evidence is essential for a credible portfolio and must be designed into the first worker, not bolted onto an unsafe interim engine. Payments, email, dashboard, cloud and Workflows belong to the approved longer roadmap but are not prerequisites to demonstrate the core queue concept.

**Postpone:** Kafka, Redis, Kubernetes, microservices, multi-tenancy, hosted SaaS/billing, generic workflow engine, arbitrary code execution, SDK/plugin ecosystems, priorities/bulk/recurring scheduling, and adaptive retry machinery. Remove any implication that the simulated report produces files or that a future architecture diagram is implemented. No source deletion is recommended merely to reduce class count.

## 13. Ownership and learning plan

### Study order tied to the existing code

| Step | Read / understand | Practical exercise and completion question |
|---|---|---|
| 1. Build and startup | `pom.xml`, `ResqApplication`, `application.yml` | Draw diagnostic vs normal startup. Explain why the latter can alter schema and why `package` differs from `verify`. |
| 2. Domain semantics | `JobType`, `JobStatus`, `RetryPolicy`, their tests | Calculate attempts 1–3, permanent failure and manual requeue on paper. Explain budget vs lifetime count. |
| 3. One-attempt execution | `ReportPayload`, `GenerateReportHandler`, `JobHandler`, `JobHandlerRegistry` | Trace transient attempt 1 then 2 through direct method calls. Identify who is supposed to retry; explain why no report file exists. |
| 4. HTTP contract | `JobRequest`, `JobResponse`, `ApiJsonConfig`, `ApiExceptionHandler`, `JobApiContractTests` | Trace JSON binding/constructor validation/Bean Validation. Explain why a passing `/__contract/jobs` test is not submission. |
| 5. Relational integrity | V1, `JobEntity`, `JobAttemptEntity` | Explain every CHECK/unique/FK/index. Work through SQL NULL behavior and running attempt outcome. Identify unenforced transition invariants. |
| 6. Persistence and transactions | Both repositories, wiring/mapping tests, proposal §§5–7 | Explain `@Modifying`, service transaction ownership, partial conflict target and unknown commit. Contrast a proxied call with self-invocation/outer transaction. |
| 7. Safe verification | `JobPersistenceIT`, role script, migration README | Identify full-table cleanup and test identity boundaries; propose isolated cleanup without running it. Explain positive vs negative privilege tests. |
| 8. Diagnostics/security | `DatabaseConnectionCheck`, `DatabaseConnectionFailure`, `DatabaseUrlPolicy` | Explain certificate chain vs hostname, safe public messages vs retained causes, and why properties/mocks do not prove TLS. Never inspect private files as an exercise. |
| 9. Engine design, after approval | Spec §§5–6 and failure matrix | Write transaction timelines for two workers, stale completion, crash after effect, dispatch rejection and recovery/finish races. Implement only in the approved batch. |
| 10. Operations/product | Spec §§12–14; later runbooks | State a measured SLO/workload and what evidence would justify adding infrastructure. Have another developer attempt setup unaided. |

Budget learning by completion of these exercises rather than a fixed number of days. After each batch, explain one successful path and one failure path without an agent. If you cannot explain a query or test, pause expansion and trace it with synthetic inputs.

### Debugging workflow

1. Reproduce the smallest permitted scope: pure policy, MVC slice, wiring, then separately authorized PostgreSQL integration. Do not jump from a unit assertion to starting the normal app with live credentials.
2. Read actual test counts, failures and selected class names. Distinguish compile/package success from assertion success and excluded classes.
3. For HTTP, inspect DTO binding and advice with synthetic values. Keep raw request secrets and private exception messages out of logs/chat.
4. For persistence, identify active transaction owner, schema, effective role, commit/rollback and stale entity state. The owner performs protected-input/live checks unless restrictions are explicitly changed.
5. For engine issues, reconstruct job ID, attempt number, claim generation, lease time, current owner and transition. This is a proposed operational practice until those fields are written by a real engine.
6. Preserve a minimal failing test or controlled reproduction and state the boundary it verifies. Never “fix” database tests by silently using a substitute database or reducing TLS verification.

### Interview questions you should answer independently

- Why does HTTP 202 have to follow commit, and what happens if the connection drops during commit?
- Why do a unique index and `ON CONFLICT` not finish the idempotency feature?
- What is the difference between retry budget, lifetime attempts and claim version?
- Why does a legal enum transition not prove safe concurrency?
- What does `SKIP LOCKED` accomplish, and why must handler execution occur after releasing the transaction?
- How can an expired worker still send an email, and what does fencing actually protect?
- What happens when a worker has claimed a job but the executor rejects dispatch?
- How do native SQL writes interact with a JPA persistence context?
- What do the 166 tests prove? Which two test classes were not run and why?
- Why can the runtime role lack DDL while the application process still possesses schema-owner power?
- Why choose this service over JobRunr for a real user? What evidence would change your mind?

## 14. Final verdict

| Dimension | Current assessment | Potential / condition |
|---|---|---|
| Idea | Established background-processing problem; not inherently original | Worthwhile learning target and possible narrow operational tool |
| Execution | Readable foundations, incomplete integration and verification | Stronger once one real durable job path exists |
| Engineering depth | Some sound policy/schema design; most distributed reliability is still written plans | Crash/concurrency/uncertain-outcome evidence would demonstrate depth |
| Originality | Core features overlap mature alternatives | Failure explanation/replay ergonomics need validated user benefit |
| Code quality | Generally compact and maintainable; safety/test boundaries need work | Improve targeted seams, not a broad rewrite |
| Resume potential | Accurately describe foundations today; no invented processing/benchmark claims | A reproducible two-worker crash/recovery demo could be compelling |
| Real-world usefulness | No usable durable queue API/engine yet | Depends on secure operation, integration experience and independent trials |
| Commercial potential | Unvalidated; not ready to sell or host for customers | Requires adoption evidence plus operating/support/security capability |

**1. Is ResQ worth continuing?** Yes, as a bounded backend engineering and learning project. Continue through a reliable PostgreSQL-backed vertical slice and assess developer usefulness afterwards. Commercial success is not established.

**2. Am I overengineering it?** The core database/transaction/lease design addresses real failure modes. The overall roadmap is too broad to pursue before the core works. Excess documentation/platform planning is a larger current issue than excessive abstraction in the 998 lines of main Java.

**3. What is the biggest development mistake?** Treating isolated foundations, plans and test counts as a substitute for a verified end-to-end slice, while the owner loses track of what actually runs. AI assistance is not the defect; unclear acceptance boundaries and insufficient independent explanation are.

**4. What should I focus on next?** Safe, explicitly authorized isolated persistence verification, followed by durable POST/get/list with semantic idempotency and restart evidence. Then the smallest bounded worker with correct claim/recovery semantics.

**5. What should be removed or postponed?** Postpone optional platforms, generic orchestration, SaaS features and adaptive behavior. Keep the existing seven-phase order; do not rewrite the approved stack. Isolate legacy container tests from the supported lifecycle in an approved batch and consolidate current documentation, preserving history.

**6. What would make it impressive?** Show a job durably accepted, survive restart, retry with recorded attempts, compete safely between two instances, recover after a killed worker, reject a stale completion, and explain an external-effect uncertainty window. Publish reproducible commands, sanitized evidence and measured latency/recovery behavior. Be able to explain every transaction and failure boundary yourself.

No implementation, migration, deployment, commit or push is authorized by this report. The proposed next changes require the project's normal explicit batch approval.
