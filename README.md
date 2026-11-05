# ResQ

ResQ is a planned PostgreSQL-backed background-job processing service for Java applications. The backend contains Spring Boot startup, Actuator health, PostgreSQL connectivity configuration, JPA/Flyway integration, and a container-backed integration test. Job entities, job APIs, workers, retries, Kafka, and a dashboard are not implemented. See `CODEX.md` for what has actually been verified.

The primary design is in `ResQ_Project_Specification_Updated.md`. Read `CODEX.md` for actual progress and verification evidence.

## Requirements

- JDK 21; set `JAVA_HOME` to its installation directory and put its `bin` directory on PATH.
- Maven 3.6.3 or newer. No Maven wrapper is included yet.
- Network access to Maven Central for the first dependency resolution.
- A running Docker engine supporting Linux containers and Docker Compose v2 for local PostgreSQL. Testcontainers also needs access to a working Docker engine and may download images on its first run.

Check the versions used by your terminal:

```powershell
java -version
mvn -version
```

Maven's output must also identify the intended Java installation. Starting the application now requires PostgreSQL and database environment variables. Tests use their own temporary PostgreSQL container rather than the Compose database.

## Local PostgreSQL

Start your existing Docker engine, then verify it is reachable:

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

## Test and build

From the project root:

```powershell
mvn verify
```

This compiles for Java 21, runs two integration test methods, and packages `target/resq-0.0.1-SNAPSHOT.jar`. The shared test class starts isolated PostgreSQL 17 on a random mapped port, injects its connection settings, starts Spring Boot on a random HTTP port, and verifies JDBC/JPA `SELECT 1`, Flyway validation, and HTTP health. It generates its temporary password in memory. No local database credentials or running Compose service are needed for the tests.

The tests intentionally fail when Docker is unavailable; they do not silently skip or fall back to an in-memory database. To check compilation and packaging only:

```powershell
mvn -DskipTests package
```

This compiles the test source but does **not** prove database connectivity or passing tests.

## Run and check health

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

Expected response: HTTP 200 with a JSON `status` field equal to `UP`; additional health-group metadata may appear. Actuator now includes its database health contributor through the configured DataSource. Details remain hidden; the integration test verifies JDBC/JPA directly. Health does not prove job processing. Stop the application with Ctrl+C.

The application binds to loopback by default. Only the health endpoint is exposed through Actuator, with component details hidden and endpoint discovery disabled. `SERVER_PORT` and `SERVER_ADDRESS` can override the defaults. For example, before starting:

```powershell
$env:SERVER_PORT = '8081'
```

Then use port 8081 in the health URL. Authentication and production deployment are outside this task; keep the local defaults for development.

## Startup and structure

- `pom.xml` defines the Java target, Spring Boot version, dependencies, and executable-JAR packaging.
- `src/main/java/com/example/resq/ResqApplication.java` is the entry point. `SpringApplication.run` creates the Spring application context; `@SpringBootApplication` enables configuration, auto-configuration, and component scanning under this package. Spring Boot starts the embedded web server and configures Actuator from the dependencies and YAML.
- `src/main/resources/application.yml` supplies the application name, local server defaults, and restricted health exposure. It contains no credentials.
- `src/test/java/com/example/resq/ResqApplicationTests.java` verifies PostgreSQL/JPA/Flyway and full startup/health through Testcontainers. No separate health controller is needed because Actuator implements it.
- `compose.yaml` starts the local PostgreSQL service; `.env.example` documents its environment inputs without real credentials.
- `src/main/resources/db/migration/README.md` explains future versioned SQL migrations. No job migration exists yet.
- `.gitignore` excludes build outputs, local IDE configuration, logs, and local environment files.
- `AGENTS.md` defines working instructions; `CODEX.md` records decisions and task history. The specification remains the primary design document.

Database dependencies were introduced in the approved connectivity task. Spring Data JPA supplies repository/persistence integration and Hibernate; the PostgreSQL JDBC driver speaks PostgreSQL's protocol; the Flyway starter plus PostgreSQL module discovers and applies migrations; test-scoped Testcontainers modules manage isolated databases for tests. All versions come from Boot's dependency management. Validation remains deferred until request payloads exist.

Configuration uses `DB_URL` if provided; otherwise it builds a JDBC URL from `DB_HOST` (default `127.0.0.1`), `DB_PORT` (default `5432`), and `DB_NAME` (default `resq`). `DB_USERNAME` and `DB_PASSWORD` have no defaults. JPA open-in-view is disabled; `ddl-auto: validate` prevents automatic table creation/update. Flyway runs on startup before JPA initialization, scans `classpath:db/migration`, validates migration history, and has destructive clean disabled. No SQL migrations exist yet, so an initial no-migrations warning is expected. Flyway may create its own schema-history table; no application tables are introduced.

Both Compose and Testcontainers use `postgres:17-alpine`, a deliberate PostgreSQL 17 major-version choice rather than `latest`. The patch image is not pinned by digest; image updates can change the patch release.

The project uses Spring Boot 4.1.2 and its managed JUnit 6 test stack, explicitly approved as a departure from the specification's JUnit 5 wording. Jackson JSON parsing in the test comes from the web starter's dependencies; no separate JSON dependency is added.

## Observed local tooling

During initialization, the active JDK was 25.0.5.0.3 and `mvn` was absent from PATH. Maven 3.9.16 was available inside IntelliJ. In this workspace, the equivalent build command is:

```powershell
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' verify
```

Use that same executable with `spring-boot:run` to start the application if Maven remains absent from PATH. This path is machine-specific. No JDK 21 was found in the standard installation locations checked; compiling with release 21 on JDK 25 does not replace testing on an actual JDK 21. Set `JAVA_HOME` to a JDK 21 installation when available and repeat `verify` there.
