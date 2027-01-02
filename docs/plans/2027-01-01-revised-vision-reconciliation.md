# ResQ revised vision: reconciliation and plan

Date: 1 January 2027. Baseline: `main` at `0f61a3d`, clean and level with `origin/main` (cached).

This is a plan. No application code, database, account, service, commit or push was involved in writing it.

**Update, 1 January:** D2 (Neon only) is approved and the offline part of the next batch is done. The sections below describe the baseline before that work; see CODEX.md for current state.

Status words: **TESTED** (offline scope only), **IMPLEMENTED** (code exists, unverified), **IN PROGRESS**, **PLANNED**.

## 1. Executive summary

- The new direction, **Fault-Tolerant Job Execution & Collaborative Recovery Platform**, keeps the existing foundation. Nothing needs a rewrite.
- What exists is a tested set of parts plus a submit/query API. **No job has ever been stored in PostgreSQL or executed by a worker.**
- The largest risk is that gap. 211 offline tests use mocked storage. Live verification has been pending since 28 December.
- Neon is a good moment to switch: as far as the records show, nothing was ever provisioned or migrated on Supabase for ResQ, so there is no data to move.
- The five modules are more than a portfolio project needs. Section 10 gives the order in which to cut.
- Three free-tier facts change the design: Neon suspends after 5 idle minutes with a monthly compute cap, Render has no native Java and sleeps after 15 idle minutes, and Render Free blocks SMTP.

## 2. Current status and evidence

| Evidence | Scope |
|---|---|
| `mvn -o verify` on `0f61a3d`, 1 January: exit 0, **211 passed**, 0 failures/errors/skips | Offline. Storage and transactions are mocked |
| Manual `SELECT 1` over verify-full, 7 November | Supabase only. Says nothing about Neon, migrations or JPA |
| `JobPersistenceIT` | Compiled, never run |

### Feature matrix

| Module / feature | Status | What is missing |
|---|---|---|
| **1. Execution engine** | | |
| Submit, get, list, filter APIs | TESTED offline | Real database proof |
| Submission idempotency | TESTED offline; SQL IMPLEMENTED | Live race test; per-workspace keys |
| Jobs and attempts schema, entities | IMPLEMENTED | Never applied |
| Handler registry, one simulated handler | TESTED | Generic payloads, result storage |
| Bounded executor | TESTED in isolation | Not wired; see risk R4 |
| Polling, scheduled/delayed jobs | PLANNED | `next_run_at` column exists; no request field |
| Execution history | IMPLEMENTED (table only) | Writes and API |
| **2. Fault tolerance** | | |
| Failure classification, backoff, one-attempt coordinator | TESTED | Persisting outcomes |
| Claim and lease checks | TESTED in Java only | Atomic SQL claim, renewal, recovery, fencing |
| Dead-letter state | IMPLEMENTED (status only) | Transition writes |
| Manual requeue | PLANNED | All of it |
| Duplicate side-effect safeguards | PLANNED | All of it |
| **3. Failure Simulation Lab** | PLANNED | A `SimulationMode` field is the only seed |
| **4. Collaborative workspace** | PLANNED | No authentication, users, incidents or audit |
| **5. Monitoring dashboard** | PLANNED | No frontend; Actuator health only |
| **Use cases** | | |
| CSV report | PLANNED | Current handler returns a string and creates no file |
| Webhooks, email, API sync | PLANNED | All of it |

## 3. Retain, modify, remove

| Action | Items |
|---|---|
| **Retain** | Job lifecycle, retry policy, registry, failure types, coordinator, claim checks, submission/query services, fingerprinting, safe errors, V1 schema, TLS verification, connection diagnostic, test tags |
| **Modify** | `JobRequest` (payload is hard-typed to reports); `JobHandler` (result is a plain `String`); `BoundedJobExecutor` (R4); TLS trust setting and provisioning script (Neon); idempotency index (per workspace); health check (must not keep Neon awake) |
| **Remove, in an approved batch** | `ResqApplicationTests`, `compose.yaml`, Testcontainers dependencies. They cannot run in this setup |
| **Obsolete direction** (kept as history) | Supabase as the current database; Google Cloud deployment and Workflows phases; the previous phase 3 to 7 order |

### Conflicting documentation

- `AGENTS.md` named Supabase and the old phase order. Updated on 1 January.
- The specification body (sections 4, 5.3, 10, 16, 19, 20) still describes the old stack and roadmap. A new section 0 supersedes them.
- `README.md` mixes three dated status summaries. Consolidate it when the next batch closes.
- The five-member ownership split was written for the old phases. It needs a decision (D6).

## 4. Architecture

### Current

```mermaid
flowchart LR
    Client[curl / tests] --> API[JobController]
    API --> Services[Submit and query services]
    Services -. never run against a database .-> DB[(PostgreSQL: jobs, job_attempts)]
    Parts[Registry, retry policy, coordinator, bounded executor, claim checks]
    Tests[Offline tests with mocks] --> API
    Tests --> Parts
```

The execution parts have no caller in the running application.

### Proposed

```mermaid
flowchart TB
    UI[React + TypeScript on Firebase Hosting] -->|ID token| Sec
    Auth[Firebase Authentication] -.-> UI
    subgraph Spring[One Spring Boot application on Render or local Windows]
        Sec[Spring Security: token check, workspace roles] --> REST[REST API]
        REST --> Jobs[Submission and query]
        REST --> Team[Incidents, comments, audit, recovery batches]
        REST --> Lab[Simulation Lab]
        Lab --> Jobs
        Poller[Poller, claim, lease renewal, recovery] --> Pool[Bounded workers]
        Pool --> Handlers[CSV report, webhook, email, API sync]
    end
    Jobs --> DB[(Neon PostgreSQL)]
    Team --> DB
    Poller --> DB
    Pool -->|fenced outcome| DB
    Razor[Razorpay Test Mode] -->|signed webhook| REST
```

It stays a modular monolith. Neon stores all state. Firebase only identifies users. Spring decides what they may do, using roles stored in PostgreSQL. Verifying a Firebase ID token needs only Spring's OAuth2 resource server with the project's issuer and audience, so no service-account key is required.

## 5. Neon migration assessment

Effort is small. The Java code uses standard PostgreSQL.

| Area | Finding | Action |
|---|---|---|
| **TLS trust** | `application.yml`, the diagnostic and the live test rely on pgJDBC's `LibPQFactory`, which reads a `root.crt` file. Neon's certificates chain to a public root (ISRG) | Use `DefaultJavaSSLFactory` (Java's trusted roots), keeping verify-full. This reverses the 7 November choice, which suited Supabase's own CA. Verify live |
| Live test | Its direct `DriverManager` connections set no factory | Set the same properties there |
| URL rule | Requires port 5432 and exactly `?sslmode=verify-full`. Neon's copied string has other parameters | Edit the URL by hand; leave the rule strict |
| Pooled or direct | The pooled host uses PgBouncer in transaction mode; Neon advises direct connections for Flyway | Use the **direct** host for everything at first. Pool of 3 is ample |
| Roles and schemas | Create roles with SQL, not the console (console roles are broadly privileged; verify) | Adapt `provision-roles.sql`; test it live |
| User names | Supabase's `role.project-ref` form goes away | Update comments |
| Schema exposure | Supabase Data API concern no longer applies | Leave Neon's Data API off |
| Migrations | V1 is portable | Review once more before first apply |
| Cold start | Compute wakes after idling | Confirm the 10-second connect timeout suffices |

## 6. Free-tier feasibility

| Service | Limit | Consequence for ResQ | Confidence |
|---|---|---|---|
| Neon Free | 100 CU-hours per project per month (about 400 hours at 0.25 CU), 1 GB, 5 GB transfer, suspends after 5 minutes idle, cannot be disabled | A poller that queries every few seconds keeps it awake and can exhaust the month | Official page |
| Render Free web service | Sleeps after 15 minutes without inbound traffic; about a minute to wake; 750 hours per workspace; may restart at any time; ephemeral disk; no SMTP on 25/465/587; no free background workers | Worker runs inside the web app and stops when it sleeps. Files must live in PostgreSQL | Official page |
| Render Free size | 0.1 CPU, 512 MB | Spring Boot startup may be very slow. **Unproven** | Official glossary example |
| Render and Java | No native runtime; needs a Dockerfile built by Render | No local Docker needed, but the image can't be tried locally | Search of Render docs |
| Firebase Spark | Auth and Hosting free (about 10 GB stored, 360 MB a day). Cloud Storage needs the paid plan | Don't use Firebase Storage | Third-party summaries; check the official pricing page |
| Razorpay | Test Mode | Webhook needs a public URL; a sleeping service misses the first delivery and relies on retries | Not verified |

Design rules that follow:

1. The poller sleeps until the next due time, wakes immediately on a new submission, and backs off past 5 minutes when idle.
2. No keep-alive pingers.
3. The platform health check must not query the database.
4. Delayed jobs may run late while the host sleeps. Say so in the demo.
5. The local Windows run is the primary demo. The hosted one is secondary.

## 7. Risks, prioritized

| # | Risk | Mitigation |
|---|---|---|
| R1 | SQL, mappings, grants and transactions have never run on PostgreSQL | Next batch |
| R2 | Scope exceeds what one learner can explain and defend | Cut order in section 10; one batch at a time |
| R3 | Idempotency keys are global; with teams, one could see another's job | Scope keys by workspace before authentication ships |
| R4 | `BoundedJobExecutor` frees a slot before its thread is ready again, so a dispatch right after can be rejected. With claiming, that strands a claimed job until the lease expires | Fix and test when wiring the poller |
| R5 | Neon compute exhausted by polling, health checks or a forgotten local run | Rules in section 6; watch usage |
| R6 | Render cannot run the app acceptably | Small deployment spike early; local demo as fallback |
| R7 | A public Failure Lab is abused | Sign-in, role, rate limit, synthetic handlers, separate workspace |
| R8 | Simulations described as real failures | Label every simulation; real crash test kills a local JVM |
| R9 | Replay or canary repeats an external effect | Idempotency per handler; show the uncertainty before approval |
| R10 | Error text leaks secrets into incidents | Fingerprint from job type, failure kind and an error code, never raw messages |

## 8. What can proceed offline

| Can be built and unit-tested | Needs a real database |
|---|---|
| Generic payload and handler contracts; CSV generation; error codes and incident fingerprints; poller timing and backoff logic; token-check and role rules with test tokens; recovery and canary decision rules; React screens against sample data | Migrations; idempotency races; claiming; leases and fencing; recovery; restart durability; every recovery metric |

Offline work should not run far ahead. Claim and lease SQL will shape the code around it.

## 9. Roadmap

Sizes are relative, not time estimates. Each phase needs approval.

| Phase | Work | Acceptance | Size |
|---|---|---|---|
| **1. Persistence and APIs** | Neon switch, roles, V1, live tests, submit/get/list end to end | Migration applies; parallel duplicates give one job; job retrieved after restart | S |
| **2. Execution and fault tolerance** | Generic payloads; poller, claim with `SKIP LOCKED`, workers, attempts, retries, leases, recovery, delayed jobs | Two local instances never share a claim; killed JVM's job recovers; stale result rejected | XL |
| *2a. Deployment spike (proposed)* | Put the bare app on Render and Neon | It starts, answers and sleeps/wakes, or we drop hosting | S |
| **3. Practical handlers** | Real CSV report stored in PostgreSQL with a size cap; simulated email; API sync; Razorpay webhook last | All run through one engine | M |
| **4. Failure Lab** | Outage, slow service, permanent failure, duplicate, saturation, simulated crash | Each scenario is reproducible and reports measured results | M |
| **5a. Sign-in and dashboard** | Firebase tokens, Spring Security, one workspace with roles, job and worker views, requeue | Unauthorized calls rejected and tested | L |
| **5b. Incidents** | Grouping, assignment, status, comments, audit | Same failure groups once; actions are recorded | M |
| **6. Controlled recovery** | Approval by a second person, canary sample, bounded batches, stop rule | A failing canary halts the batch; audit shows why | L |
| **7. Verification and release** | Benchmarks, reliability suite, docs, deployment, demo script | Reproducible commands and real numbers | M |

Two changes from your order are proposed: the deployment spike moves early, and phase 5 is split.

Database interruption should be simulated by injecting faults in the application, never by disrupting Neon. A single hosted instance cannot really crash one worker, so label the hosted version a simulation.

## 10. If the scope is too large

Cut from the top:

1. External API sync handler.
2. Razorpay webhooks.
3. Comments.
4. Multiple workspaces (keep the `workspace_id` column, ship one team).
5. Utilization charts.
6. Two-person approval (keep a confirmation and an audit record).
7. Hosted deployment (keep the local demo and a recording).

Do not cut: durable submission, safe claiming, leases and recovery, attempt history, the Failure Lab's core scenarios, and canary recovery. Those are what make the project distinctive in an interview.

Not recommended at all: recurring cron schedules, real email delivery (SMTP is blocked on Render Free), virtual threads without a measurement that justifies them.

Fault-tolerant queues are an established category (JobRunr, Temporal). The portfolio value is that you can demonstrate and explain the failure handling, not that it is new.

## 11. Learning roadmap

| Phase | Learn | Be able to answer |
|---|---|---|
| 1 | Transactions, isolation, unique indexes, JPA versus native SQL | Why must `202` follow the commit? |
| 2 | Executors, thread safety, `SKIP LOCKED`, leases, fencing | What if a paused worker wakes after its lease expired? |
| 3 | Generics, strategy and registry patterns, streaming output | How do you add a job type without touching the engine? |
| 4 | Timeouts, backoff and jitter, fault injection | What does your crash test prove, and what doesn't it? |
| 5 | Tokens, Spring Security filter chain, authorization | Why isn't a valid Firebase login enough? |
| 6 | State machines, idempotent effects | Why can a canary not guarantee a safe replay? |
| 7 | JVM profiling, latency percentiles | Where is the bottleneck, and how do you know? |

For each batch: trace one success path and one failure path yourself before approving the next.

## 12. Recommended next batch: Neon readiness and persistence proof

**Code and docs (offline):**

1. Switch the TLS factory in `application.yml`, the diagnostic and `JobPersistenceIT`, with tests. Keep verify-full.
2. Adapt the provisioning script, `.env.example` and live-test steps to Neon.
3. Add a live test for parallel duplicate submissions.
4. Write the restart check as exact commands.

**Owner, after reviewing the above:** create a Neon Free project, create the roles, run the checks. Each live run is authorized separately.

**Acceptance:**

- `--check-db` succeeds against Neon with verify-full.
- V1 applies to the test schema and Hibernate validation passes.
- `JobPersistenceIT` passes; the app role cannot delete or alter.
- Parallel submissions with one key create one job.
- A job submitted before a restart is returned after it.
- Neon usage shows no unexpected consumption.

Out of scope: worker, authentication, frontend, deployment.

## 13. Decisions needing approval

| # | Decision | Recommendation |
|---|---|---|
| D1 | Adopt this vision and roadmap, including the early spike and split phase 5 | Yes |
| D2 | Replace Supabase with Neon, and change the TLS trust source | Yes |
| D3 | Approve the next batch (section 12) | Yes |
| D4 | Email | Clearly labelled simulation |
| D5 | Workspaces | One team first; schema ready for more |
| D6 | Is this solo or the five-member team? | Your call; affects ownership and pace |
| D7 | Is there a placement or demo date? | Tell me; it decides how much of section 10 to cut now |

## Sources

- [Neon plans](https://neon.com/docs/introduction/plans) and [secure connections](https://neon.com/docs/connect/connect-securely)
- [Neon Flyway guide](https://neon.com/guides/spring-boot-flyway)
- [Render free services](https://render.com/docs/free) and [language support](https://render.com/docs/language-support)
- Firebase figures: [third-party summary](https://www.macrostack.net/pricing/firebase); confirm at [firebase.google.com/pricing](https://firebase.google.com/pricing)
