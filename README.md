# ResQ

ResQ is a planned PostgreSQL-backed background-job processing service for Java applications. Current code includes Spring Boot startup, Actuator health, PostgreSQL/JPA/Flyway configuration, tested lifecycle/retry/handler/registry components, and API DTOs, validation, and safe JSON error handling. There are no functioning job submission endpoints, workers, automatic retry execution, Kafka, or dashboard.

**28 December 2026, persistence Batch 1 (IMPLEMENTED, not verified against PostgreSQL):** the `jobs`/`job_attempts` migration, JPA entities and repositories exist. Normal startup now needs `DB_URL` ending in `?sslmode=verify-full`, plus `DB_MIGRATION_USERNAME` and `DB_MIGRATION_PASSWORD`, and the roles in `docs/database/provision-roles.sql`. 166 offline tests passed; live checks are pending ([how to run them](src/main/resources/db/migration/README.md)). The 7 November table below predates this.

## Verified progress (7 November 2026)

| Area | Status and evidence |
| --- | --- |
| Lifecycle and retry policy | TESTED: latest run has 3 JobStatus and 12 RetryPolicy tests passed |
| Simulated report and payload validation | TESTED: 7 handler and 3 payload tests passed; no actual report file or external side effect |
| Handler registry | TESTED: 10 tests passed for lookup, registration validation, payload checks, and delegation |
| API models/validation/errors | TESTED: 37 MVC contract cases using a controller in test sources only; no successful production submission endpoint |
| Original startup and HTTP health | Historically TESTED before database dependencies were introduced; this does not verify current database-enabled startup |
| Supabase/JPA/Flyway and current HTTP health | User manually verified JDBC/TLS/SELECT 1. Spring/Hikari startup, JPA, Flyway and current HTTP health remain unverified |
| Legacy Compose/Testcontainers | Retained historical setup, not used by current development; original integration run failed at Docker discovery |
| Manual read-only connection check | TESTED: user supplied DB_CHECK_OK and exit 0 over verified TLS, no migrations; 86 offline diagnostic/category cases passed. Agent did not run the live check |
| Java 25 build/package | TESTED: clean release-25 source/test compilation, 72 tests pass, executable JAR packaged; no application/database startup claimed |
| Job submission, persistence, and workers | PLANNED; no job APIs, entities, repositories, SQL migrations, or execution engine |

Previous Batch 2 reported 72 passes on JDK 25 targeting Java 21 (historical). The 7 November clean migration run again passed all 72 cases (35 unit + 37 MVC), zero failures/errors/skips, now compiling and running on Java 25. Class-file major version 69 confirms the new target; Java 21 is no longer a target. The project remains in roadmap Phase 1; API contracts and isolated later-phase components exist, but no background job engine exists.

Earlier read-only preparation batch: **98 database-independent tests passed** , zero failures/errors/skips; executable packaging passed. URL-validation fix: **151 passed**; latest trust-source/category refinement: **158 passed** (72 core/MVC + 86 diagnostic/category), zero failures/errors/skips, with executable packaging. JDBC is mocked in query tests, not connected to a substitute database. The agent performed no live Supabase check or current HTTP health verification; user manual JDBC evidence is recorded below.

## Requirements

- JDK 25; set `JAVA_HOME` to its installation directory and put its `bin` directory on PATH.
- Maven 3.6.3 or newer.
- Network access to Maven Central for the first dependency resolution.
- For future database-enabled startup: approved Supabase Free JDBC/TLS settings and credentials. No Docker/WSL/Linux/local database required.

Check the versions used by your terminal:

```powershell
java -version
mvn -version
```

Maven's output must also identify the intended Java installation. Starting the application now requires PostgreSQL and database environment variables. Pure/MVC tests need no database; the retained container integration class is a legacy test, not the current Supabase test strategy.

## Supabase Free PostgreSQL — manual JDBC connection verified

Current development is native Windows with Java 25/Maven and Supabase Free hosted PostgreSQL. No Docker, WSL, Linux, or local PostgreSQL. On 7 November the user manually verified the Session Pooler JDBC connection on port 5432 using LibPQFactory, sslmode=verify-full and the Supabase CA certificate. The user provided this exact terminal evidence; the agent did not inspect private inputs or rerun the check:

```text
DB_CHECK_OK: SELECT 1 returned 1 over verified TLS; no migrations ran.
Connectivity check exit code: 0
```

**TESTED scope:** JDBC connection/authentication, TLS certificate and hostname verification, and SELECT 1 for that manual run. No migrations ran. Spring/Hikari startup, JPA, Flyway and durable job storage remain unverified. Latest Codex run: **158 database-independent tests passed**, zero failures/errors/skips. No tests rerun in this documentation-only update. **Next milestone: Flyway migrations and durable job storage**, PLANNED, awaiting explicit approval; nothing implemented or executed in that milestone yet.

Application configuration requires DB_URL, DB_USERNAME, and DB_PASSWORD from the process/IDE environment. DB_URL must have the shape `jdbc:postgresql://SESSION_POOLER_HOST:5432/postgres`, optionally followed by exactly `?sslmode=verify-full`. No other query options, embedded credentials, or fragments are accepted by the diagnostic. Copy the actual Session Pooler host/username locally from Supabase; the host here is a placeholder. Supabase API keys are not JDBC database credentials. `.env.example` has blank inputs; Spring Boot does not automatically read `.env`. Never commit real credentials or paste them into logs/chat.

Normal Spring startup uses Hikari with at most 3 client connections, no minimum idle connections, and a 10-second pool-acquisition timeout. Both application configuration and diagnostic request `sslmode=verify-full` and `org.postgresql.ssl.LibPQFactory`; connection/socket timeouts are 10 seconds. With no explicit sslrootcert, this factory uses `%APPDATA%\postgresql\root.crt` on Windows. These are conservative initial pool values, not measured capacity or a guarantee of the provider's connection budget. JDBC URL parameters override driver properties, so the normal application's URL must also follow the allowlisted contract above; do not add other TLS overrides. The diagnostic actively validates that contract before opening any connection.

**TLS trust-source correction:** the earlier explicit DefaultJavaSSLFactory used Java's default SSL context and did not load pgJDBC's root.crt file. Installing a certificate in Windows alone did not establish that Java was using it; the exact earlier JSSE trust-store selection depends on runtime settings that were not inspected. The application now explicitly selects LibPQFactory to use the reported PEM trust-file setup. The agent did not open that file or validate its reported 1367-byte size/content, issuer, expiry, provenance, or compatibility with the pooler. This is a confirmed configuration mismatch fix, not proof that it was the sole cause of the live failure. The trust source changes; certificate and hostname verification remain mandatory, with no fallback to non-validating TLS.

pgJDBC performs certificate handshake/chain verification, then checks the endpoint name from DB_URL against the peer certificate with verify-full. Session pooling on port 5432 does not bypass this check. Use the Session Pooler endpoint supplied by Supabase's Connect dialog; a CA download cannot repair a certificate name mismatch. The user's successful manual run verifies these checks for that run, without independently inspecting the CA or live endpoint here. Earlier TLS_VERIFICATION_FAILURE reports covered both trust and hostname failures and could not tell which occurred.

Sources: [pgJDBC TLS](https://jdbc.postgresql.org/documentation/ssl/), [LibPQFactory path/trust loading](https://github.com/pgjdbc/pgjdbc/blob/master/pgjdbc/src/main/java/org/postgresql/ssl/LibPQFactory.java), [MakeSSL verification sequence](https://github.com/pgjdbc/pgjdbc/blob/master/pgjdbc/src/main/java/org/postgresql/ssl/MakeSSL.java), [Supabase SSL guidance](https://supabase.com/docs/guides/database/connecting-to-postgres#ssl). Installed driver bytecode was also inspected without executing its SSL factories; no private file or server was accessed.

**Correction to the initial diagnostic:** it rejected all URL query parameters, so even a safe explicit `sslmode=verify-full` produced INVALID_JDBC_CONFIGURATION before JDBC was called. That was an overly restrictive local validator, not evidence of a driver or Supabase failure. The validator now accepts that exact parameter while rejecting duplicate/extra/encoded override options and weaker modes. Existing classification rules were not changed. Offline tests verify exact environment-key lookup and mocked connection/query/rollback/close behavior. The rebuilt JAR was inspected for its PostgreSQL driver, JDBC service-provider entry, and diagnostic/Boot entry points; driver discovery was tested without opening a connection. This does not verify the user's private settings or a live packaged connection.

Supabase Free is the chosen plan, not a claim of unlimited resources or guaranteed availability. Check current project quotas and connection limits before setup; review costs before any paid service. No private input, provider account, or Supabase resource was accessed by the agent.

compose.yaml, the container-dependent ResqApplicationTests, and their test dependencies are retained only as a legacy local-development reference. They are not current prerequisites. A later approved batch must add hosted-PostgreSQL test isolation and explicit cleanup; do not run legacy containers or replace PostgreSQL with an in-memory database.

### Manual read-only connection check — run these steps yourself

The agent has **not** executed this check. It uses one direct JDBC client connection to the Session Pooler, not the application's Hikari pool. The `--check-db` argument returns before Spring initialization, so no JPA, Flyway, schema history table, web server, or job code starts. It requests a read-only transaction, executes only `SELECT 1` with a five-second query timeout, verifies one row containing 1, rolls back, closes the connection, and exits. Driver protocol/transaction commands may also run; no application tables are read or written. JDBC authentication itself can appear in provider audit logs.

1. Open a fresh PowerShell terminal in the project root. Build **before loading credentials**, so Maven does not need them. Use `mvn` if available; otherwise the already-observed IntelliJ Maven path below:

```powershell
$resqMaven = (Get-Command mvn -ErrorAction SilentlyContinue).Source
if (-not $resqMaven) {
    $resqMaven = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
}
& $resqMaven '-Dtest=*Tests,!ResqApplicationTests' package
if ($LASTEXITCODE -ne 0) { throw 'Build failed; do not run the connection check.' }
```

2. Run this loading block **yourself** in that terminal. It reads only the three named entries from your private `.env`, without printing values or executing its contents. Supported format: one `NAME=value` per line, optional matching outer single/double quotes; quoted values preserve surrounding spaces. `#` and `=` inside values are preserved. No shell expansion, escapes, inline-comment removal, `export`, or multiline values are supported. Keep comments on separate lines. Do not enable PowerShell tracing or share the private file. The existing .gitignore covers `.env` and `.env.*`; a differently named copy such as `.env copy.example` is not covered by those patterns. Keep private copies out of staging; only `.env.example` is the approved public template. No private file/copy was inspected in this batch.

```powershell
$resqInputs = @{}
try {
    Get-Content -LiteralPath .\.env -Encoding UTF8 -ErrorAction Stop | ForEach-Object {
        if ($_ -match '^\s*(DB_URL|DB_USERNAME|DB_PASSWORD)\s*=(.*)$') {
            $resqName = $Matches[1]
            $resqValue = $Matches[2].Trim()
            if ($resqValue.Length -ge 2 -and (
                ($resqValue.StartsWith('"') -and $resqValue.EndsWith('"')) -or
                ($resqValue.StartsWith("'") -and $resqValue.EndsWith("'")))) {
                $resqValue = $resqValue.Substring(1, $resqValue.Length - 2)
            }
            if ($resqInputs.ContainsKey($resqName)) { throw 'Duplicate database setting.' }
            $resqInputs[$resqName] = $resqValue
        }
    }
    foreach ($resqName in 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD') {
        if ([string]::IsNullOrWhiteSpace($resqInputs[$resqName])) {
            throw 'A required database setting is missing or blank.'
        }
    }
    foreach ($resqName in 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD') {
        [Environment]::SetEnvironmentVariable($resqName, $resqInputs[$resqName], 'Process')
    }
} finally {
    $resqInputs.Clear()
    Remove-Variable resqInputs, resqName, resqValue, Matches -ErrorAction SilentlyContinue
}
```

3. Run the diagnostic, then remove its process variables. Use a fresh terminal as directed: cleanup removes these variables rather than restoring previous values. The Java command contains no credentials:

```powershell
try {
    java -jar .\target\resq-0.0.1-SNAPSHOT.jar --check-db
    $resqCheckExit = $LASTEXITCODE
} finally {
    foreach ($resqName in 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD') {
        [Environment]::SetEnvironmentVariable($resqName, $null, 'Process')
    }
    Remove-Variable resqName -ErrorAction SilentlyContinue
}
Write-Host "Connectivity check exit code: $resqCheckExit"
```

Success is **both** exit code `0` and:

```text
DB_CHECK_OK: SELECT 1 returned 1 over verified TLS; no migrations ran.
```

Failure is exit code `1` and a fixed, categorized message such as `DB_CHECK_FAILED [TLS_VERIFICATION_FAILURE]: ...`, without the URL, username, password, hostname, raw server/exception text, or stack trace. The original cause remains internal and must never be logged or printed as a stack trace.

| Category | Evidence used / local next check |
| --- | --- |
| AUTHENTICATION_FAILURE | SQLState class 28 (including 28P01), or Java's authorization exception; check database credentials/access privately |
| TLS_CERTIFICATE_TRUST_FAILURE | Certificate-path build/validation, expiry/not-yet-valid, or recognized CA-file loading error; check CA and served chain privately |
| TLS_HOSTNAME_MISMATCH | Recognized pgJDBC hostname-verification error; compare the configured endpoint with the certificate identity locally |
| TLS_VERIFICATION_FAILURE | Generic peer/certificate/SSL error or conflicting evidence; insufficient proof to separate trust from hostname |
| NETWORK_OR_DNS_FAILURE | DNS, socket, connect, route, or socket-timeout exception; check local reachability |
| INVALID_JDBC_CONFIGURATION | Invalid/missing local inputs, invalid catalog/parameter SQLState, or missing JDBC driver; review settings privately |
| UNKNOWN_DATABASE_CONNECTION_FAILURE | Insufficient structured evidence; this is deliberately not a guess |

Classification follows nested causes and JDBC next-exception links, with cycle protection. Specific certificate evidence takes precedence over a generic network wrapper; an underlying socket timeout during a TLS handshake remains a network failure. A generic class-08 SQLState alone cannot distinguish transport, TLS, protocol, or server rejection and stays unknown. For cause-less errors, two narrow internal English-template fallbacks recognize pgJDBC hostname mismatch and JDBC's missing-driver error. Translated/changed driver templates may remain unknown. Raw text is never included in output. These categories are diagnostic hints, not proof of the exact root cause or successful connectivity.

Do not replace verify-full with weaker modes or a non-validating factory. For future trust errors, verify the PEM CA and served chain locally; for hostname mismatch, verify the endpoint identity. A trust failure can occur before hostname checking. The user's recorded successful check verifies TLS/authentication/SELECT 1 for that run; TCP reachability alone would not. No certificates were installed or system trust changed by the agent.

After rebuilding, load variables privately with the block above and rerun `java -jar .\target\resq-0.0.1-SNAPSHOT.jar --check-db`; report only the category and exit code. Earlier category-enhancement verification: **138 database-independent tests passed**; subsequent URL-validation fix: **151 passed**; latest trust-source/category refinement: **158 passed**, zero failures/errors/skips, package succeeded. SSL factories were not instantiated in tests, and no private CA file was read. The agent did not execute the real diagnostic. [PostgreSQL SQLState reference](https://www.postgresql.org/docs/current/errcodes-appendix.html).

This check does not verify Hibernate mappings, Flyway migrations, application startup, pool behavior under load, durable jobs, or the health endpoint. Running the JAR **without** `--check-db` starts the normal application, where Flyway remains enabled for future approved schema work; do not use normal startup for this read-only verification.

References: [pgJDBC TLS and hostname verification](https://jdbc.postgresql.org/documentation/ssl/), [driver properties and URL precedence](https://jdbc.postgresql.org/documentation/use/), [Supabase connection modes](https://supabase.com/docs/guides/database/connecting-to-postgres).

## Test and build

All currently available database-independent tests can run without Docker or PostgreSQL. MVC contract tests load a Spring MVC slice, with no DataSource/JPA/Flyway beans and no HTTP server:

```powershell
mvn '-Dtest=*Tests,!ResqApplicationTests' test
```

If `mvn` is not on PATH, use the bundled Maven executable documented below with the same arguments. This selection excludes `ResqApplicationTests`, the existing Docker/database integration class. It does not verify database connectivity. The five domain unit-test classes also run independently of Spring.

`JobStatus` implements the specification's allowed status edges; `canTransitionTo` checks an edge and `transitionTo` returns its target or throws. Self-transitions and every unlisted edge are invalid. `DEAD -> PENDING` represents a future authorized manual requeue; these structural rules do not implement permissions, audit, attempt reset, lease ownership, or due-time checks.

`RetryPolicy` is an immutable plain Java record configured through its constructor, for example `new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(30))`. `retryDelayAfterFailure(attemptsStarted, transientFailure)` returns an optional delay: present means retry after that duration; empty means permanent failure or exhausted budget, so the caller should transition a processing job to `DEAD`. Counts include the failed first execution. Delay is `min(maxDelay, baseDelay * 2^(attemptsStarted - 1))`. Positive durations and valid counts are required; doubling is capped before overflow. Optional jitter is omitted. This code does not execute, sleep, schedule, or persist jobs, and is not wired into Spring yet.

For three total transiently failing attempts: `PENDING -> PROCESSING -> RETRY_WAIT` (1 second), then `PROCESSING -> RETRY_WAIT` (2 seconds), then `PROCESSING -> DEAD` (no fourth execution). The example is exercised as plain Java in `RetryPolicyTests`.

The old full-suite command below still includes the retained Docker-dependent integration class. It is not a valid current database-verification command; do not run it expecting a green full build until an approved Supabase integration-test strategy is implemented:

```powershell
mvn verify
```

Historically this suite combined the 72 database-independent cases with two container-based integration methods. The compiler target is now Java 25. If all tests pass, Maven packages `target/resq-0.0.1-SNAPSHOT.jar`. That legacy integration class is written to start isolated PostgreSQL 17 on a random mapped port, inject connection settings, start Spring Boot on a random HTTP port, and check JDBC/JPA `SELECT 1`, Flyway validation, and HTTP health. Those integration assertions have not yet executed successfully. It generates its temporary password in memory. No local database credentials or running Compose service are needed for the tests.

The legacy integration class intentionally errors without Docker; it is excluded from the current supported test selection. No test has been silently converted to a pass or to a substitute database. To check compilation and packaging only:

```powershell
mvn -DskipTests package
```

This compiles the test source but does **not** prove database connectivity or passing tests.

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
- `src/main/java/com/example/resq/job/JobStatus.java` defines structural status transitions; `src/main/java/com/example/resq/retry/RetryPolicy.java` calculates capped retry delays and exhaustion decisions. They are not wired into an execution engine.
- `src/test/java/com/example/resq/job/JobStatusTests.java` and `src/test/java/com/example/resq/retry/RetryPolicyTests.java` test these rules without Spring or a database.
- `src/main/resources/application.yml` supplies the application name, local server defaults, and restricted health exposure. It contains no credentials.
- `src/test/java/com/example/resq/ResqApplicationTests.java` is written to verify PostgreSQL/JPA/Flyway and full startup/health through Testcontainers; its execution is blocked. No separate health controller is needed because Actuator implements it.
- `compose.yaml` is legacy, inactive local-container configuration; `.env.example` now lists blank Supabase JDBC environment inputs.
- `src/main/resources/db/migration/README.md` tracks versioned SQL migrations and isolated verification steps. V1 defines jobs and attempts; PostgreSQL execution remains unverified.
- `.gitignore` excludes build outputs, local IDE configuration, logs, and local environment files. CODEX and the specification are no longer ignored and are tracked in Git.

Database dependencies were introduced in the approved connectivity task. Spring Data JPA supplies repository/persistence integration and Hibernate; the PostgreSQL JDBC driver speaks PostgreSQL's protocol; the Flyway starter plus PostgreSQL module discovers and applies migrations; test-scoped Testcontainers modules manage isolated databases for tests. Batch 2 adds the validation starter and replaces the general test starter declaration with the MVC test starter, which includes the existing test tooling plus MVC slice support. All versions remain managed by Boot 4.1.2.

Configuration requires `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` without local/credential defaults. Basic JDBC over verified TLS was manually verified on 7 November; application startup was not. JPA open-in-view is disabled; `ddl-auto: validate` prevents automatic table creation/update. Flyway runs on startup before JPA initialization, scans `classpath:db/migration`, validates migration history, and has destructive clean disabled. Flyway connects with its own schema-owner login and applies V1 to the `resq` schema (`RESQ_DB_SCHEMA` overrides it), where it also keeps its history table. The schema must already exist.

Historical only: the retained Compose and Testcontainers code use `postgres:17-alpine`, a deliberate PostgreSQL 17 major-version choice rather than `latest`. The patch image is not pinned by digest; image updates can change the patch release.

The project uses Spring Boot 4.1.2 and its managed JUnit 6 test stack, explicitly approved as a departure from the specification's JUnit 5 wording. Jackson JSON parsing in the test comes from the web starter's dependencies; no separate JSON dependency is added.

## API contract foundation (no job submission endpoint)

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

`JobApiContractTests` uses Boot's `@WebMvcTest` and MockMvc. Its `@TestComponent` controller exists only under `src/test`, at `/__contract/*`, validates without saving or executing jobs, and returns 204 for valid contract input. It never returns 202 acceptance or creates a job. There is no production JobController or functioning `POST /api/v1/jobs`; the test confirms that route returns 404 in the MVC slice. No database/server starts during these tests, and test fixtures are not packaged in the production application. Typed payload selection currently covers GENERATE_REPORT only; extend the contract deliberately when another real job type is introduced.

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


## Approved roadmap — all service integrations PLANNED

### Phase 1 — Supabase PostgreSQL

**IN PROGRESS:** Supabase Free Session Pooler JDBC/TLS connection manually TESTED by the user. Next: Flyway migrations and durable job storage, pending approval, including schema/test isolation and migration-role decisions. Idempotency and submission/query APIs remain PLANNED. Keep separate protected credentials and return 202 only after a successful database commit when submission is implemented.

**Exit evidence:** basic JDBC connection now manually verified; migrations, invalid/duplicate/concurrent submissions and retrieval after restart remain unverified. Agree isolated database/schema and safe cleanup before database writes. No Docker, WSL, Linux, local PostgreSQL or substitute database in this setup. Manual SELECT 1 does not complete Phase 1.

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

## Architecture ownership

ResQ owns single-job execution, retry budgets, attempts, and failure recovery. Final-phase Google Cloud Workflows owns orchestration across services; workflow retries must not duplicate ResQ-managed external effects. Stable operation IDs and idempotency apply across webhook, job, email, and orchestration boundaries. No universal exactly-once claim is made.

## Historical local setup — superseded, do not run for current development

The following original instructions are preserved to explain existing artifacts and earlier failures; they are not prerequisites or authorization. Supabase Free replaces this local setup as of 7 November.

### Original local PostgreSQL instructions

The following instructions are for when Docker has been installed and started by you. They have not yet been verified in this environment:

```powershell
docker version
docker compose version
```

In the terminal you will use to start PostgreSQL and Spring Boot, enter credentials without placing the password literal in shell history:

```powershell
$env:DB_USERNAME = Read-Host 'Local database username'
$resqSecurePassword = Read-Host 'Local database password' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $resqSecurePassword).Password

docker compose config --quiet
docker compose up -d --wait postgres
docker compose ps
```

These variables last for that terminal session. Database name defaults to `resq`; host port defaults to `5432`. Use `DB_NAME` and `DB_PORT` to override them before starting Compose and the application. PostgreSQL runs in a Docker container with a named data volume, exposed only at `127.0.0.1:<DB_PORT>`. Spring Boot runs on your host and connects there over JDBC. No local PostgreSQL installation is required.

Credentials are not stored in tracked files. The supplied `.env.example` has blank credential fields. You may create an ignored `.env` for Compose, but it contains plaintext credentials if filled in. Spring Boot does not automatically read it: provide the same values in the application's environment or IDE run configuration. Never print or commit credentials. Docker receives its local credentials through container environment variables; this is development configuration, not a production secret-management system.

Check SQL connectivity inside the container:

```powershell
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT 1;"'
```

That checks PostgreSQL itself. Starting Spring Boot successfully and checking health verifies the application path; the integration test additionally checks JDBC and JPA native queries against an isolated PostgreSQL instance.

Stop the local database when finished:

```powershell
docker compose stop postgres
```

The named volume preserves data. Initialization credentials apply when the volume is first created; changing environment variables later does not change an existing database user's password. Do not delete the volume to fix this without understanding the data loss. The initial Docker image creates the supplied database user as a superuser: use a dedicated local-only user/password, never production credentials. Separate least-privilege roles are future operational work.

Starting Compose can pull an image and creates a container, network, and persistent volume. Tests start temporary containers and normally clean them up automatically. Installing Docker, starting Docker Desktop on the user's behalf, changing machine settings, or deleting existing data requires explicit approval; this task does not authorize those actions.
