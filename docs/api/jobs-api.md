# Job API foundations (offline-tested, PostgreSQL integration pending)

Production controller paths now exist. They depend on the real PostgreSQL repositories and transaction manager; there is no mock production mode, in-memory queue or successful fallback. Normal startup still requires approved migration/runtime database settings and can run Flyway. Do not start it against a database without authorization.

| Method/path | Contract |
|---|---|
| POST `/api/v1/jobs` | Existing JobRequest JSON. Optional `Idempotency-Key`: 1–200 ASCII letters/digits/dot/underscore/hyphen. 202 plus Location and persisted snapshot only after successful transaction completion. |
| GET `/api/v1/jobs/{id}` | Public snapshot or 404 JOB_NOT_FOUND; malformed UUID gives 400. |
| GET `/api/v1/jobs?status=DEAD&page=0&size=20` | Optional enum filter; zero-based nonnegative page; size 1–100, default 20. `{items,page,size,totalItems,totalPages}`; newest first by createdAt then id. |

Existing request example:

```json
{"jobType":"GENERATE_REPORT","payload":{"reportName":"sales","format":"CSV","simulateFailure":"NONE"}}
```

`maxAttempts` is server-owned (`resq.jobs.max-attempts`, default 3, positive). It is not a request field. Payload constructors normalize the report name and validate CSV/simulation mode; numeric enum/text coercions are rejected by existing JSON configuration. Unrecognized extra JSON properties retain the existing Jackson behavior; fingerprints cover validated supported semantic fields, not arbitrary ignored fields.

## Idempotency and transaction contract

With a key, SHA-256 hashes a version tag and length-prefixed UTF-8 values: job type, normalized report name, format and simulation mode. Stored value is `v1:` plus 64 hex digits. Same key/equivalent semantic request returns the existing job's current snapshot and original ID; different content gives 409 IDEMPOTENCY_KEY_CONFLICT. No key means a new job on each request. Keys have no implemented expiry; row retention remains a future policy.

The service starts an explicit READ COMMITTED transaction, calls insertIfAbsent, reads the inserted row or keyed existing row, compares fingerprints where needed, and maps the response. TransactionTemplate completes commit before returning to the controller. No service response is synthesized from an unpersisted UUID or app-clock timestamp. Missing readback or failed begin/query/commit cannot produce a successful acceptance response.

The public submission method rejects an already active transaction. This avoids the audit's ambiguity where an inner service returns before a webhook's outer transaction commits. Future atomic event+job submission needs a separately reviewed internal contract; do not call this method from an outer webhook transaction or change it to REQUIRES_NEW as a shortcut.

Connection loss during commit may mean the row committed even though the request returned 503. Retry using the same key. Without a key, uncertain outcomes may create duplicates. Mock tests establish response/control flow, not PostgreSQL isolation/uniqueness or real commit behavior.

## Safe errors and response data

- Invalid body/key/page/enum/UUID: 400, existing ApiError shape (VALIDATION_FAILED, INVALID_JSON or framework HTTP_400 as appropriate).
- Missing job: 404 JOB_NOT_FOUND.
- Conflicting key: 409 IDEMPOTENCY_KEY_CONFLICT.
- Repository/transaction failure: 503 SERVICE_UNAVAILABLE, fixed public message; causes retained internally, never returned or logged by the service.
- Unexpected bugs: existing safe 500 INTERNAL_ERROR.

Snapshots omit payloads, fingerprints, lease owners and raw stored error text. Until a trusted error-writing path exists, any stored last_error maps to a fixed generic summary. Success-handler result strings are internal execution outcomes, not part of this API.

## Tests/debugging

Run ordinary `mvn -o verify` using the documented bundled Maven executable if needed. JobControllerTests uses the actual controller, services and TransactionTemplate with mocked repositories and transaction manager. JobSubmissionServiceTests checks insert/read/commit ordering, rollback, duplicates, readback failure and ambient transaction rejection. JobQueryServiceTests checks stable pagination/filtering and safe snapshots. Existing contract-harness tests remain isolated from production controller tests.

Start debugging at the controller for binding errors, submission service for key/fingerprint/transaction decisions, and query service for page/filter behavior. Inspect mock invocation order and fixed error codes with synthetic inputs. PostgreSQL verification, restart persistence and concurrent duplicate submission tests remain mandatory future work. There is no authentication in this batch; retain loopback access.
