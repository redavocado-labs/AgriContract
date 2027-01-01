# Inspection service

Inspection-service owns Level 1.5 inspector assignment and report data in
`inspection_db`. An eligible authenticated INSPECTOR must own the active
assignment for a contract and milestone before report material is persisted.
Missing, ended, and other-owner assignments are denied without distinguishing
them. An assignment is not a reservation of authorization for a later write;
the persistence boundary rechecks ownership under a database lock.

The service provides internal report identity allocation, insert/read
persistence, and an actor-scoped query for active assignments awaiting a
confirmed report. These are application capabilities, not a public pending
query or a complete signed-submission workflow. Report identity and evidence
are immutable through the application and insert/read repository; this is not
protection against privileged direct SQL changes. Level 1.5 does not use the
Level 2 `PENDING_REVIEW` report state.

## Integration and schema

The internal user-service profile is checked for INSPECTOR role, verified KYC,
and a valid or explicitly unlimited authorization expiry. The client fails
closed on dependency errors. It uses `X-Internal-Secret`, matching the frozen
`serviceAuth` header.
User-service calls use RestClient with Jetty's total request/response timeout,
including streaming the body, a separate connection timeout, and bounded response
sizes. The client stops its transport on shutdown.

The assignment and report tables belong to inspection-service. Report binding
uses a same-database foreign key to the assignment; cross-service identifiers
are not database foreign keys. The application stores Level 1.5 report material
but does not itself verify file bytes or hashes, create signatures, close the
assignment, or publish the confirmed event. These operations require a trusted
confirmation workflow and coordinated transaction.

The #143 caller must start a transaction and acquire the milestone lock before
calling the report boundary, which locks the assignment. Signature, report,
assignment closure and outbox work must commit or roll back together. The report
boundary requires an existing transaction; it does not close or publish itself.

Merged PR #209 supplies the assignment lifecycle and V2/V3 migrations; merged
PR #227 supplies deterministic hash calculation and verification. The persistence
boundary does not yet orchestrate these capabilities; confirmation/publication
remains owned by #143.

Flyway migrations must be applied in V1/V2/V3/V4 order. In particular, deploying
V4 before V2 and V3 does not cause default Flyway to backfill the earlier
versions automatically. MySQL 8.0.16 or later is required for enforced CHECK
constraints.

## Configuration and validation

Provision an `inspection_db` database and set `DB_USERNAME`, `DB_PASSWORD`,
`GATEWAY_INTERNAL_SECRET`, and `SERVICE_INTERNAL_SECRET`. Optional settings
include `DB_HOST` (default `localhost`), `DB_PORT` (3312), `SERVER_PORT`
(8087), and `USER_SERVICE_URL` (`http://localhost:8081`).

`INSPECTION_LEVEL2_BUFFER_WINDOW_DAYS` sets the Level 2 report deadline in
Vietnam business days (1–30, default 10). Keep it aligned with contract-service's
Level 2 buffer and `VIETNAM_HOLIDAYS` calendar: this configuration is independent
and does not automatically synchronize the two services.

From `backend`, with Docker available, run:

```text
mvn -B -pl inspection-service -am test --no-transfer-progress -Dapi.version=1.44
```

Only `/actuator/health` is publicly accessible. See
`docs/design/inspection-phase2-design.md` for the authoritative design;
V4 implements its full two-tier report schema, with Level 1.5 required fields,
assignment binding and one-report-per-assignment uniqueness enforced by MySQL.
Level 2 workflows remain separate; #266 will add the Level 2 commission foreign
key when its target table exists. Persistence tests use fresh disposable MySQL
databases. An existing development database with the earlier PR-owned V4 checksum
requires an explicit owner migration decision; do not run Flyway repair or clean
automatically.

## Level 1.5 assignment lifecycle

The cancellation event `inspection.level1_5_cancelled` shares the request queue on
`agricontract.contracts`; both routing keys also bind the restricted DLQ through
the direct inspection DLX. Event receipts and lifecycle changes share a transaction.
Cancellation deletes a waiting row and queues an Operator CANCELLED command, or
ends an active assignment at `cancelledAt` and queues an inspector CANCELLED command
using the current verified User Service email. Nothing open is a no-op. Invalid
messages are rejected to the DLQ; dependency failures follow the retry policy.
The email lookup currently runs while the milestone lock is held. A pre-lock lookup
plus assignment revalidation alone is unsafe: while waiting for the lock, the
inspector's verified email can change, and the cancellation notification would
retain the stale address. Moving the lookup requires a reviewed way to revalidate
or resolve the recipient without that lock, while keeping the receipt, cancellation,
and notification atomic. Assignment changes also require a retry after revalidation.
If cancellation predates a retry-created assignment, the assignment ends at its
start time to preserve the timeline constraint. The original event ID and business
timestamp are recorded in an after-commit log; the event itself is not changed.
The review requires persisting `freeCancelUntil`, a change from the current D57 design.
Migration V9 adds the stored deadline without changing existing assignment history.
`inspection.assignment.free-cancel-hours` defaults to 4 and must be between 1
and 720 hours (30 calendar days); invalid configuration prevents startup.
V9 backfills historical assignments using the leader-approved D57 four-hour baseline
and enforces a non-null deadline. A delayed retry of a previously
failed request can still create a stale assignment after cancellation (D57); there is no tombstone.

The contract-facing `inspection.level1_5_assigned` event uses exchange
`agricontract.inspection` and that event type as routing key. Contract-service #494
declares a durable consumer queue and binding. If the binding is absent at runtime,
mandatory publication is returned as unroutable and later outbox rows are held back.

Consume `inspection.level1_5_requested` with shared `EventEnvelopeCodec` and
`ProcessedEventStore`. The processed-event claim and assignment changes share a
transaction. An existing active assignment is a no-op; database milestone locks
and the active-slot unique key protect concurrent requests.

The client reads the authoritative pool from user-service's private
`GET /internal/v1/users/inspectors/eligible` using `X-Internal-Secret`. The endpoint
and its security implementation are owned by merged PR #307, not this service.
The frozen serviceAuth header now agrees with the runtime header. Candidates are
INSPECTOR + VERIFIED with authorization expiry null or strictly after the UTC clock;
Buyer/Seller reputation locks do not apply. Selection is uniformly random with no
ADMIN/OPERATOR/ARBITRATOR override. Empty pools create no assignment and emit a
structured OPERATOR operational alert; human-facing delivery remains a gap.

Timeout ends the previous assignment and inserts a new row, excluding every
inspector previously assigned to the milestone. Empty replacement pools leave the
old assignment ended. `ended_at` moves only from NULL to a value. `closeConfirmed()`
requires the caller's transaction; the downstream report workflow owns the actual
call and atomic report confirmation. The persistence boundary above does not yet invoke it.

V2 requires `report_due_business_days INT NOT NULL` and `report_due_at TIMESTAMP(6)
NOT NULL`, with duration 1..30 and deadline at or after assignment time enforced
by `chk_l15_deadline`. There is no nullable legacy-deadline path. Inspection has
no production legacy rows requiring guessed deadlines; development databases
using the old V2 must be reset explicitly before verification. V1/V3 are unchanged.
Timeout occurs at the deadline; confirmation must be strictly before it.

Set `VIETNAM_HOLIDAYS` to a nonempty comma-separated list of ISO holiday dates
(`YYYY-MM-DD`) for the operating years. Operations must maintain this list annually;
no holiday dates are hardcoded. Missing, blank, comma-only, malformed or impossible
dates fail startup. Tokens are trimmed, duplicates collapse, and empty comma tokens
are ignored only when at least one valid date remains.

The pure-Java shared `com.agricontract:java-business-calendar` implementation uses
Asia/Ho_Chi_Minh Monday-Friday dates excluding configured holidays. Assignment date
is day zero; the deadline is 23:59:59.999 ICT on the Nth subsequent business day,
returned and persisted as a UTC Instant. The scan interval defaults to 60000 ms
(`INSPECTION_ASSIGNMENT_SCAN_INTERVAL_MS`). The service port remains 8087.

The Rabbit consumers validate envelopes and delegate to application use cases. The
processed-event claim, assignment changes, and outbox writes commit together.
Invalid payloads go directly to the DLQ. Transient failures use the listener retry policy.

`inspection-svc.user.staff_account_changed` receives staff events from `agricontract.user`.
The service persists deliveries from all four owned DLQs before acknowledgment and exposes metadata-only operations under `/api/v1/admin/dlq/inspection/**`. Apply the migrations and `ops/dead-letter-grants.sql` for the deployment's runtime account. The default Compose configuration uses `root`; that account is not restricted by these grants. Append-only enforcement requires a separate runtime account without broader schema, global, or inherited write privileges on `dead_letter_action`, plus a separate migration account configured through `spring.flyway.user` and `spring.flyway.password`. A message without a readable event ID can only be parked; redelivery after commit but before ACK can create another such row.

The monitor counts stored `OPEN` and `PROPOSED` records and passively probes the four broker DLQs using isolated connections. The passive broker count includes ready messages but not unacknowledged in-flight deliveries, so it is not a total of all broker-held messages. Probe and database failures are logged without payloads or broker details.

Replay sends the stored bytes to the original queue with mandatory routing and publisher confirmation. The shared publisher removes broker death headers, expiration and the authenticated user ID, and sends with persistent delivery; other stored AMQP properties are restored, but JSON serialization does not guarantee preservation of every AMQP header type. Broker confirmation and MySQL commit are not atomic: a timeout or connection loss can leave the broker outcome unknown, and a retry can redeliver the original event ID. Consumers must retain their event-ID deduplication. A `503` means no confirmed database transition, not proof the broker did not accept the delivery.

Configure `inspection.dlq-monitor.enabled` (default true), `.interval-ms` (300000),
and `.timeout-ms` (3000) through Spring configuration.
