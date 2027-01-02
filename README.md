# ResQ — Fault-Tolerant Job Execution & Collaborative Recovery Platform

**Direction revised 1 January 2027 (PLANNED):** job execution, fault tolerance, a Failure Simulation Lab, a team recovery workspace and a dashboard. Most of it does not exist yet. Neon PostgreSQL Free is the only database host; no Neon project exists yet. See the [reconciliation plan](docs/plans/2027-01-01-revised-vision-reconciliation.md). Offline suite on 1 January: 216 passed; no database verification.

ResQ is a PostgreSQL-backed background-job service under development, not yet a verified functional MVP. Production submit/get/list controllers and transactional application services now exist and are tested offline with mocked storage. PostgreSQL migrations, mappings, queries and durable acceptance remain unverified. No production poller, claiming, automatic retry execution or recovery flow is enabled.

Normal startup needs `DB_URL` ending in `?sslmode=verify-full`, `DB_USERNAME`, `DB_PASSWORD`, `DB_MIGRATION_USERNAME` and `DB_MIGRATION_PASSWORD`. See the [API contract](docs/api/jobs-api.md). Earlier progress and test evidence is recorded in [CODEX.md](CODEX.md).

## Requirements

- JDK 25; set `JAVA_HOME` to its installation directory and put its `bin` directory on PATH.
- Maven 3.6.3 or newer.
- Network access to Maven Central for the first dependency resolution.
- For database-enabled startup: a Neon PostgreSQL project and roles ([setup steps](docs/database/provider-verification-checklist.md)). No Docker/WSL/Linux/local database.

Check the versions used by your terminal:

```powershell
java -version
mvn -version
```

Maven's output must also identify the intended Java installation. Starting the application now requires PostgreSQL and database environment variables. Pure/MVC tests need no database; the retained container integration class is a legacy test, not the current test strategy.

## Neon PostgreSQL

**PLANNED:** no Neon project exists and nothing has been verified against it. [Setup and verification](docs/database/provider-verification-checklist.md) covers creating the project, least-privilege roles, private settings, a read-only connection check, the live persistence test and a restart check.

Every connection uses `sslmode=verify-full` with `org.postgresql.ssl.DefaultJavaSSLFactory`, which trusts the certificate authorities that ship with Java. That includes Flyway's separate connection, which does not inherit Hikari's properties. Use Neon's direct host: the diagnostic and startup reject `-pooler` hosts. Runtime connections are limited to three, with no idle minimum.

## Test and build

Use the existing bundled Maven executable documented below if Maven is not on PATH:

```powershell
mvn -o verify
```

This is now the supported offline default. Surefire excludes `postgresql` and `legacy-docker` tagged tests. No PostgreSQL substitute, live JDBC, Flyway migration or container is used by that selection. It compiles integration test source without running it, executes unit/MockMvc/wiring tests, then packages the application.

The earlier special `-Dtest=*Tests,!ResqApplicationTests` selection is no longer necessary. The old `mvn verify` Docker setup failure remains historical evidence in CODEX.md; build configuration now explicitly excludes that suite. Live test selection and the authorization acknowledgment are documented in the [provider checklist](docs/database/provider-verification-checklist.md), not enabled by ordinary verify.

Test groups: policy/registry/simulated-handler tests; original isolated validation harness; production controller and real services with mocked repositories/transaction manager; request fingerprint, query, submission, one-attempt execution, capacity and advisory lease tests. Offline passes do not prove PostgreSQL locking, durable acceptance or restart recovery.

`JobStatus` validates structural edges, not permissions or claim ownership. `RetryPolicy` computes a capped delay or exhaustion decision, not a scheduled retry. The coordinator combines them for one synchronous handler invocation; it never polls or persists state. BoundedJobExecutor must be explicitly constructed and has no waiting job queue. Execution deadlines are validated configuration, not an implemented timer/interruption mechanism.

## Run and check health

These commands require a reachable PostgreSQL database and credential environment variables. Current database-enabled startup is unverified; with PostgreSQL absent, a working HTTP demo is blocked. Rebuild before using the JAR if you need it to contain the latest source changes.

```powershell
mvn spring-boot:run
```

Alternatively, after a successful build:

```powershell
java -jar target/resq-0.0.1-SNAPSHOT.jar
```

In a second terminal:

```powershell
curl.exe -i http://127.0.0.1:8080/actuator/health
```

Expected after successful database-enabled startup: HTTP 200 with a JSON `status` field equal to `UP`; additional health-group metadata may appear. Actuator includes its database health contributor through the configured DataSource. Details remain hidden; the integration test is written to check JDBC/JPA directly, but is currently blocked. Health does not prove job processing. Stop the application with Ctrl+C.

The application binds to loopback by default. Only the health endpoint is exposed through Actuator, with component details hidden and endpoint discovery disabled. `SERVER_PORT` and `SERVER_ADDRESS` can override the defaults. For example, before starting:

```powershell
$env:SERVER_PORT = '8081'
```

Then use port 8081 in the health URL. Authentication and production deployment are outside this task; keep the local defaults for development.

## Startup and structure

- `pom.xml` defines the Java target, Spring Boot version, dependencies, and executable-JAR packaging.
- `src/main/java/com/example/resq/ResqApplication.java` is the entry point. `SpringApplication.run` creates the Spring application context; `@SpringBootApplication` enables configuration, auto-configuration, and component scanning under this package. Spring Boot starts the embedded web server and configures Actuator from the dependencies and YAML.
- `src/main/java/com/example/resq/job/JobStatus.java` defines structural status transitions; `src/main/java/com/example/resq/retry/RetryPolicy.java` calculates capped retry delays and exhaustion decisions. They are reused by the offline single-attempt coordinator; no production scheduler/database execution engine is enabled.
- `src/test/java/com/example/resq/job/JobStatusTests.java` and `src/test/java/com/example/resq/retry/RetryPolicyTests.java` test these rules without Spring or a database.
- `src/main/resources/application.yml` supplies the application name, local server defaults, and restricted health exposure. It contains no credentials.
- `src/test/java/com/example/resq/ResqApplicationTests.java` is written to verify PostgreSQL/JPA/Flyway and full startup/health through Testcontainers; its execution is blocked. No separate health controller is needed because Actuator implements it.
- `compose.yaml` is legacy, inactive local-container configuration; `.env.example` lists blank JDBC environment inputs.
- `src/main/resources/db/migration/README.md` tracks versioned SQL migrations and isolated verification steps. V1 defines jobs and attempts; PostgreSQL execution remains unverified.
- `.gitignore` excludes build outputs, local IDE configuration, logs, and local environment files. CODEX and the specification are no longer ignored and are tracked in Git.

Database dependencies were introduced in the approved connectivity task. Spring Data JPA supplies repository/persistence integration and Hibernate; the PostgreSQL JDBC driver speaks PostgreSQL's protocol; the Flyway starter plus PostgreSQL module discovers and applies migrations; test-scoped Testcontainers modules manage isolated databases for tests. Batch 2 adds the validation starter and replaces the general test starter declaration with the MVC test starter, which includes the existing test tooling plus MVC slice support. All versions remain managed by Boot 4.1.2.

Configuration requires `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` without local/credential defaults. Database-enabled startup is unverified. JPA open-in-view is disabled; `ddl-auto: validate` prevents automatic table creation/update. Flyway runs on startup before JPA initialization, scans `classpath:db/migration`, validates migration history, and has destructive clean disabled. Flyway connects with its own schema-owner login and applies V1 to the `resq` schema (`RESQ_DB_SCHEMA` overrides it), where it also keeps its history table. The schema must already exist.

Historical only: the retained Compose and Testcontainers code use `postgres:17-alpine`, a deliberate PostgreSQL 17 major-version choice rather than `latest`. The patch image is not pinned by digest; image updates can change the patch release.

The project uses Spring Boot 4.1.2 and its managed JUnit 6 test stack, explicitly approved as a departure from the specification's JUnit 5 wording. Jackson JSON parsing in the test comes from the web starter's dependencies; no separate JSON dependency is added.

## Original API contract foundation (historical harness)

The following explains the earlier DTO/harness work. Production endpoints now exist as described in [jobs-api.md](docs/api/jobs-api.md); real PostgreSQL integration is still pending.

`JobRequest` contains required `JobType jobType` and `ReportPayload payload`. The currently supported request shape matches the specification:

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

Jackson binds JSON to the typed records. Numeric enum ordinals are rejected through Jackson 3's `spring.jackson.datatype.enum` setting; `ApiJsonConfig` rejects integer/float/boolean coercion into text. Unsupported enum names and malformed field shapes fail binding. `ReportPayload`'s existing constructor still owns payload rules; its new `InvalidPayloadException` subtype carries a fixed safe field/message and remains an `IllegalArgumentException`. No payload rules were copied into the DTO. Spring Bean Validation, invoked with `@Valid`, checks the request's `@NotNull` fields after binding.

`JobResponse` defines a future job snapshot: ID, type, status, attempt counts, timestamps, and optional sanitized last-error summary. It creates no IDs or acceptance state, excludes raw payloads, and omits null optional fields. A future persistence service must supply real persisted data and sanitize lastError. Current response serialization tests use an explicitly test-only fixture, not a stored job.

`ApiExceptionHandler` centralizes error translation into `ApiError`: timestamp (ISO-8601), numeric status, code, safe message, and an errors array containing field/message pairs. Invalid input is 400 (`VALIDATION_FAILED` or `INVALID_JSON`). Framework errors preserve status/headers such as 404, 405/Allow, and 415; unexpected failures become a generic 500 `INTERNAL_ERROR`. No rejected values, parser details, exception names, stack traces, request bodies, or authorization headers are returned. This is HTTP error sanitization, not a claim of complete log-redaction infrastructure.

`JobApiContractTests` uses Boot's `@WebMvcTest` and MockMvc. Its `@TestComponent` controller exists only under `src/test`, at `/__contract/*`, validates without saving or executing jobs, and returns 204 for valid contract input. It never returns 202 acceptance or creates a job. That isolated harness still excludes the production controller; its 404 assertion describes only the harness slice. JobControllerTests separately covers the actual production controller/services with mocked storage, not real persistence. No database/server starts during these tests, and test fixtures are not packaged in the production application. Typed payload selection currently covers GENERATE_REPORT only; extend the contract deliberately when another real job type is introduced.

## First simulated job

`JobType.GENERATE_REPORT` identifies the supported handler; it cannot select arbitrary executable classes. `ReportPayload` validates three required fields at construction:

| Field | Rule |
| --- | --- |
| `reportName` | Nonblank; surrounding whitespace stripped; normalized name at most 100 Java characters; no remaining ISO control characters |
| `format` | Exactly `CSV` (case-sensitive) |
| `simulateFailure` | Explicit `SimulationMode.NONE`, `TRANSIENT`, or `PERMANENT`; null rejected |

The payload is a plain Java record, not an HTTP DTO or database entity. `GenerateReportHandler.execute(payload, attemptNumber)` requires a positive one-based attempt number. It returns a simulated description for NONE, throws `TransientFailureException` on attempt 1 for TRANSIENT (later attempts succeed), or always throws `PermanentFailureException` for PERMANENT. A future caller will classify these typed failures and apply the retry policy. Validation errors are rejected before execution; they are not simulated dependency failures.

```java
var handler = new GenerateReportHandler();
var payload = new ReportPayload("monthly-sales", "CSV", ReportPayload.SimulationMode.NONE);
String result = handler.execute(payload, 1);
// "Simulated report: monthly-sales (CSV)"
```

The handler is stateless: the caller supplies the attempt number rather than the handler keeping counters. It does not schedule retries, sleep, change status, create CSV files, or access a database. Unit tests compose it with policy/status rules without implementing a worker. See `execution/ReportPayload.java`, `execution/GenerateReportHandler.java`, and their two test classes.

## Handler registry

`JobHandler<P>` defines a handler's job type, accepted Java payload class, and single-attempt execution method. `GenerateReportHandler` implements it without changing report behavior. `JobHandlerRegistry` defaults to the report registration and also accepts an explicit collection of handlers for extension/testing. Construction rejects duplicate types and null registrations/metadata; registrations are copied into an immutable map.

```java
var registry = new JobHandlerRegistry();
var payload = new ReportPayload("monthly-sales", "CSV", ReportPayload.SimulationMode.NONE);
String result = registry.execute(JobType.GENERATE_REPORT, payload, 1);
// "Simulated report: monthly-sales (CSV)"
```

`handlerFor(type)` finds the registered instance or throws a clear missing-registration error. `execute(type, payload, attemptNumber)` looks it up, checks the Java payload class, and delegates to the same handler execution method. Typed temporary/permanent failures propagate unchanged. This accepts an already constructed payload, not JSON; it does not schedule work or enforce claim ownership. The generic helper uses `Class.cast` with no unchecked cast.

To extend it, add the approved JobType and a `JobHandler<NewPayload>` implementation, then supply that handler in the registration collection. Registry dispatch needs no additional switch. Currently the enum admits only GENERATE_REPORT; unknown strings are not accepted by this typed API, and missing-registration tests use an empty registry rather than inventing a dummy production job type. No Spring registration or worker wiring has been added.

Chosen future presentation interface: a React + TypeScript monitoring dashboard in revised Phase 5, only after core reliability. No dashboard code or dependencies exist yet.

## Observed local tooling

During initialization, the active JDK was 25.0.5.0.3 and `mvn` was absent from PATH. Maven 3.9.16 was available inside IntelliJ. In this workspace, the equivalent build command is:

```powershell
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' verify
```

The existing IntelliJ Maven 3.9.16 uses Oracle JDK 25.0.5.0.3; no tool installation or machine setting was changed. The POM sets java.version=25; Boot's parent derives Maven compiler release 25. Use `mvn -version` to check Maven's actual JDK. Historical Java 21 targeting has been retired. `spring-boot:run` still requires verified database settings and is not part of this migration's evidence.


## Roadmap (revised 1 January 2027)

1. Persistence and REST APIs — **IN PROGRESS**; live Neon verification pending
2. Execution and fault tolerance — PLANNED
3. Practical job handlers — PLANNED
4. Failure Simulation Lab — PLANNED
5. Dashboard and collaboration — PLANNED
6. Controlled recovery — PLANNED
7. Final verification and deployment — PLANNED

Details, risks and cut order: [reconciliation plan](docs/plans/2027-01-01-revised-vision-reconciliation.md). ResQ owns job execution, retries and recovery; retries do not guarantee exactly-once external effects. Razorpay Test Mode only, and no paid services.

## Legacy local setup

`compose.yaml` and the Testcontainers suite are retained from the original local-Docker plan. They are not prerequisites and should not be run; the old instructions are in Git history.
