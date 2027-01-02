# Neon PostgreSQL setup and verification

Neon PostgreSQL Free is ResQ's only database host. Follow the steps in order, on Windows, in IntelliJ.

**Status: PENDING.** No live step has been run. The project owner runs them. Neon details come from its documentation read on 1 January 2027; if the console differs, trust what you see and note it.

## Rules

- Free plan only. Add no payment method. If Neon asks for a card, stop.
- Never paste passwords, hostnames, user names, connection strings or application logs into chat, issues or the repository. **Flyway and driver logs print the database host.** Report only counts, categories and test names.
- Keep `sslmode=verify-full`. Never weaken it to get past an error.
- Stop ResQ when you are done. An open application or a polled health endpoint can keep Neon awake and spend compute hours.

## Step 1. Create the Neon project

1. Sign up at neon.com and choose **New Project** on the Free plan.
2. Name it `resq`. Keep the default Postgres version (18). Pick the Asia region nearest you (Singapore, if listed).
3. Leave Neon Auth and the Data API off.
4. Click **Connect**. Turn **Connection pooling off** (it is on by default). The host must not contain `-pooler`.
5. Note the host and database name, and write the URL in this shape, with no user, password or `channel_binding`:

```text
jdbc:postgresql://<direct-host>:5432/<database>?sslmode=verify-full
```

**Success:** you have a URL in exactly that shape.

## Step 2. Create roles and schemas

Open **SQL Editor** in the Console and run the whole of [provision-roles.sql](provision-roles.sql) once. Create these four roles only this way: roles made with the Console's buttons can read and write all data.

| Role | Used by | Can |
|---|---|---|
| `resq_migrator` | Flyway | Own and change schema `resq` |
| `resq_app` | Running service | Read, insert and update rows in `resq` |
| `resq_it_migrator` | Flyway in the live test, and its cleanup | Own and change schema `resq_it` |
| `resq_it_app` | Live test | Read, insert and update rows in `resq_it` |

### Set and rotate the passwords

A role cannot log in, or be reset in the Console, until it has a password. The SQL Editor saves statements in its history, so the first password is a throwaway.

1. Run this with four different long random throwaway values (20 characters or more):

```sql
ALTER ROLE resq_migrator WITH PASSWORD '<temporary-1>';
ALTER ROLE resq_app WITH PASSWORD '<temporary-2>';
ALTER ROLE resq_it_migrator WITH PASSWORD '<temporary-3>';
ALTER ROLE resq_it_app WITH PASSWORD '<temporary-4>';
```

2. For each role: select the branch, open **Roles** under "Postgres database", choose **Reset password** from the role's menu. Copy the generated password straight into your `.env` (step 3). It never appears in SQL history.

To rotate later, repeat item 2 and restart ResQ; open sessions keep the old password until they close. Anyone with access to the Neon project can view role passwords.

### Check the roles

```sql
SELECT rolname,
       rolsuper OR rolcreatedb OR rolcreaterole OR rolbypassrls OR rolreplication AS elevated,
       pg_has_role(rolname, 'neon_superuser', 'member') AS neon_admin,
       has_schema_privilege(rolname, 'resq', 'CREATE') AS can_create_in_resq,
       has_schema_privilege(rolname, 'resq_it', 'CREATE') AS can_create_in_resq_it
FROM pg_roles WHERE rolname LIKE 'resq\_%' ORDER BY rolname;
```

**Success:** `elevated` and `neon_admin` are `false` in all four rows. Only `resq_migrator` is `true` for `can_create_in_resq`, and only `resq_it_migrator` for `can_create_in_resq_it`.

| Problem | Fix |
|---|---|
| `role "..." already exists` | The script already ran. It is one transaction, so run the check query instead |
| `cannot update password for role without password` | Do item 1 before resetting |
| `insecure password` | Use a longer, more random temporary value |
| `permission denied` creating a role or schema | Run as the project owner role (`neondb_owner`) |

## Step 3. Store the settings privately

In IntelliJ, create a file named `.env` in the project root with these lines, filled in. The test URL is the same as `DB_URL`.

```text
DB_URL=
DB_USERNAME=resq_app
DB_PASSWORD=
DB_MIGRATION_USERNAME=resq_migrator
DB_MIGRATION_PASSWORD=
RESQ_IT_DB_URL=
RESQ_IT_DB_USERNAME=resq_it_app
RESQ_IT_DB_PASSWORD=
RESQ_IT_DB_MIGRATION_USERNAME=resq_it_migrator
RESQ_IT_DB_MIGRATION_PASSWORD=
```

Do not put these in IntelliJ run configurations; the helpers below load them into one terminal only.

Open the terminal (**Alt+F12**, PowerShell) and confirm Git ignores the file:

```powershell
git check-ignore .env      # success: prints .env
```

## Step 4. Build and define the helpers

Build **before** loading credentials.

```powershell
java -version              # success: version "25...
$mvn = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
& $mvn -o clean verify
```

**Success:** `Tests run: 216, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

Then paste these helpers (needed in every new terminal that loads credentials). They copy named entries from `.env` without printing or executing anything.

```powershell
function Import-ResqSettings([string[]] $Names) {
    foreach ($name in $Names) {
        $found = @(Get-Content -LiteralPath .\.env -Encoding UTF8 -ErrorAction Stop |
            Where-Object { $_ -match "^\s*$name\s*=" })
        if ($found.Count -ne 1) { throw "Expected exactly one $name entry." }
        $value = ($found[0] -split '=', 2)[1].Trim()
        if ($value -match '^"(.*)"$' -or $value -match "^'(.*)'`$") { $value = $Matches[1] }
        if ([string]::IsNullOrWhiteSpace($value)) { throw "$name is blank." }
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
    }
}
function Clear-ResqSettings([string[]] $Names) {
    foreach ($name in $Names) { [Environment]::SetEnvironmentVariable($name, $null, 'Process') }
}
```

| Problem | Fix |
|---|---|
| `java -version` is not 25 | `$env:JAVA_HOME = 'C:\Program Files\Java\jdk-25.0.5.0.3'; $env:Path = "$env:JAVA_HOME\bin;$env:Path"` |
| Maven cannot resolve something offline | Run once without `-o` |
| `Unable to delete ... target` | Stop any running ResQ first |

## Step 5. Verify connectivity and TLS (read only)

Runs `SELECT 1`: no Spring, no Flyway, no table access.

```powershell
$names = 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD'
try {
    Import-ResqSettings $names
    java -jar .\target\resq-0.0.1-SNAPSHOT.jar --check-db
    "exit code $LASTEXITCODE"
} finally { Clear-ResqSettings $names }
```

**Success:** `DB_CHECK_OK: SELECT 1 returned 1 over verified TLS; no migrations ran.` then `exit code 0`.

| `DB_CHECK_FAILED` category | Check |
|---|---|
| AUTHENTICATION_FAILURE | User name and password in `.env`; password was reset after the throwaway |
| TLS_CERTIFICATE_TRUST_FAILURE | Java 25; no `javax.net.ssl.trustStore` override; antivirus that intercepts TLS |
| TLS_HOSTNAME_MISMATCH | The host is exactly what Neon shows |
| TLS_VERIFICATION_FAILURE | Either of the two above |
| NETWORK_OR_DNS_FAILURE | Port 5432 is reachable (some college or office networks block it); retry once |
| INVALID_JDBC_CONFIGURATION | URL shape from step 1; no `-pooler`; all three values present |
| UNKNOWN_DATABASE_CONNECTION_FAILURE | Retry once, then report the category |

## Step 6. Migration, validation, persistence and concurrency tests

**Writes to `resq_it` only.** Flyway applies V1, Hibernate validates the entities against it, then 21 tests run and delete the rows they created. **Read [V1](../../src/main/resources/db/migration/V1__create_jobs_and_attempts.sql) first: once applied, it must not be edited.**

```powershell
$names = 'RESQ_IT_DB_URL', 'RESQ_IT_DB_USERNAME', 'RESQ_IT_DB_PASSWORD',
         'RESQ_IT_DB_MIGRATION_USERNAME', 'RESQ_IT_DB_MIGRATION_PASSWORD'
try {
    Import-ResqSettings $names
    & $mvn -o '-Dtest=JobPersistenceIT' '-Dresq.test.excludedGroups=legacy-docker' '-Dresq.live-tests.authorized=true' test
} finally { Clear-ResqSettings $names }
```

**Success:**

- `Successfully applied 1 migration to schema "resq_it", now at version v1` (later runs: `is up to date`)
- `Tests run: 21, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`

| Acceptance criterion | Test |
|---|---|
| Migration and validation | The test context starts (Flyway, then Hibernate `validate`) |
| Eight identical submissions create one job | `parallelDuplicateSubmissionsCreateOneJob` (eight connections, one row counted) |
| Rollback leaves nothing | `rolledBackInsertLeavesNoRow` |
| Application role cannot alter the schema | `appRoleCannotChangeTheSchema` (7 statements), `appRoleHasNoElevatedAttributesOrMemberships` |
| Test isolation | `testRoleHasNoAccessToTheApplicationSchema` |

| Problem | Meaning and fix |
|---|---|
| `Tests run: 21 ... Errors: 21` | Setup failed once for all. Find the first `Caused by` |
| `... is required for the live persistence test` | Settings not loaded; check the `.env` names |
| `Test login must be the role ...` | Wrong user name for that setting |
| `Could not verify the test role ...` | Connection or password problem for that role |
| `permission denied for schema resq_it` | Step 2 did not complete; run its check query |
| `Schema validation: ...` | Entity and table disagree. A real defect: report the line, without hosts |
| `Validate failed` / checksum mismatch | V1 changed after it ran. Do not run `repair`; report it |
| Tests show as `Skipped` | The `resq.live-tests.authorized` property was missing. Not a pass |
| A single test fails | Report its name. Rows from an interrupted run may remain in `resq_it` |

## Step 7. Persistence across a restart

**Writes to `resq`.** Applies V1 there and leaves one job, which stays `PENDING` because no worker exists yet.

**Terminal 1** (paste the helpers from step 4 first):

```powershell
$names = 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD'
Import-ResqSettings $names
java -jar .\target\resq-0.0.1-SNAPSHOT.jar
```

Wait for `Started ResqApplication`. **Terminal 2** (no credentials needed):

```powershell
Invoke-RestMethod http://127.0.0.1:8080/actuator/health      # status: UP
$body = '{"jobType":"GENERATE_REPORT","payload":{"reportName":"restart-check","format":"CSV","simulateFailure":"NONE"}}'
$request = @{ Method = 'Post'; Uri = 'http://127.0.0.1:8080/api/v1/jobs'; ContentType = 'application/json'
              Headers = @{ 'Idempotency-Key' = 'restart-check-1' }; Body = $body }
$first = Invoke-RestMethod @request
$second = Invoke-RestMethod @request
$first.id -eq $second.id      # True
```

In terminal 1 press **Ctrl+C**, then run the same `java -jar` line again and wait for `Started`. In terminal 2:

```powershell
(Invoke-RestMethod "http://127.0.0.1:8080/api/v1/jobs/$($first.id)").id -eq $first.id   # True
```

Stop ResQ, then run `Clear-ResqSettings $names` in terminal 1.

**Success:** both comparisons print `True`, and the second start logs `Schema "resq" is up to date`.

Finally, in the SQL Editor, confirm who can change the application tables:

```sql
SELECT tablename, tableowner,
       has_table_privilege('resq_app', 'resq.' || tablename, 'DELETE, TRUNCATE') AS app_can_remove
FROM pg_tables WHERE schemaname = 'resq' ORDER BY tablename;

SELECT count(*) FROM resq.jobs WHERE idempotency_key = 'restart-check-1';
```

**Success:** every table is owned by `resq_migrator` (only an owner can alter or drop it), `app_can_remove` is `false`, and the count is `1`.

| Problem | Fix |
|---|---|
| `Could not resolve placeholder 'DB_...'` | Settings not loaded in terminal 1 |
| `DB_URL must end with ?sslmode=verify-full` | Correct the URL |
| `Port 8080 was already in use` | `$env:SERVER_PORT = '8081'` before starting, and use 8081 in terminal 2 |
| HTTP 503 | Database unreachable or a privilege is missing; check terminal 1, then retry with the same key |
| First request is slow or times out | Neon is waking; retry. The same key cannot create a second job |

## What this does not verify

A lost connection during commit, query performance, a Render deployment, and anything a worker does: claiming, leases, retries and recovery (Phase 2).
