# analytics-service (Node + NestJS)

Non-critical CQRS projection for AgriContract Phase 2 (`docs/design/analytics-service-phase2-design.md`).
It only listens to canonical RabbitMQ events and never calls core services. This increment (issue #118)
delivers **persistence and a working, idempotent ingestion path** (#118); #133 adds the first projections
(signed contracts and milestone outcomes); #148 adds the contract-level settlement and termination facts.

The service runs on NestJS 11 (CommonJS, Node >= 22.12, Jest; same setup as `notification-service`) for HTTP, modules and lifecycle hooks. Domain and application code stay framework-free;
Nest is used only in `infrastructure/` and `main.ts`. `/health` listens first and answers 503 until MySQL and
RabbitMQ are up (`AnalyticsLifecycle` connects in the background). SIGTERM/SIGINT run the graceful shutdown.

Built on the shared `@agricontract/eventing` library (`backend/shared/node-eventing`, issue #90).

## Layout

```
src/
  domain/                       ingested event types, money arithmetic, read-model rows
  application/
    port.ts                     IngestEventCommand, IngestedEventStore, ProjectionHandler, repositories
    usecase/ingestEvent.ts      persist the event, then run the projections registered for its type
    usecase/recordSignedContract.ts, recordMilestoneOutcome.ts, flagForceMajeure.ts   the #133 projections
    usecase/recordContractSettlement.ts, recordContractTermination.ts                  the #148 projections
  infrastructure/
    messaging/                  topology, validation (eventContracts), mapping to the command, consumers, DLQ monitor
    persistence/                MySQL: landing table store, migrations, projection repositories and registry
    http/health.controller.ts   GET /health (Nest controller)
    nest/                       Nest modules and AnalyticsLifecycle (owns MySQL, RabbitMQ, shutdown)
    runtime.ts                  production wiring of the messaging side (also used by the tests)
    lifecycle.ts                graceful shutdown
    config.ts
  main.ts                       Nest bootstrap: creates the app, enables shutdown hooks, listens
```

## How it works

```
contract-service --publish--> exchange agricontract.contracts
                                   |  (binding = eventType)
                                   v
                    durable queue analytics-svc.<eventType>  --nack--> agricontract.analytics.dlx --> analytics-svc.<eventType>.dlq
                                   |
                                   v  prefetch 20, manual ack, one consumer per subscribed event type
     1. parse envelope        invalid  -> DLQ, no retry
     2. validate producer, eventVersion, payload against the frozen contract   invalid -> DLQ, no retry, nothing written
     3. ONE DB transaction:   analytics_idempotency_log row (dedupe by eventId)
                              + analytics_ingested_event row (the validated event)
                              + projection handlers for that type (#133: dim_contract and milestone facts)
     4. ack                   (a transient failure rolls everything back and is retried 3 times: 1s, 2s)
```

A consumer exists for **every** subscribed event type from the first deploy, so a restart always drains the
backlog: events are validated, stored and acked even before their projection exists. The stored events are the
input for projections that are added later. Recipient e-mail addresses (`milestone.settled`) are removed before
anything is written; analytics never stores contact data.

| Acceptance criterion | How it is met | Test |
|---|---|---|
| Consumer dedupes events | `IdempotentConsumer` marks the `eventId` in `analytics_idempotency_log` in the same transaction as the write; a redelivery or DLQ replay of the same `eventId` is skipped. | `ingestion.spec.ts` "consumer dedupes events"; `mysql.spec.ts` (real MySQL) |
| Outage does not block producers | Producers publish to their own exchange and never wait for analytics. Queues are durable with no length limit / overflow / TTL. contract-service and escrow-service have no client or URL for analytics. | "outage does not block producers", "queues cannot push back", "not on the transaction critical path" |
| Queue backlog can catch up | Production wiring test: stop analytics, publish, restart, everything is stored exactly once (duplicates and DLQ replays are no-ops). | `runtime.spec.ts`, `ingestion.spec.ts` "queue backlog can catch up" |

Subscribed events: `contract.signed`, `milestone.settled`, `milestone.cancelled_with_penalty`,
`milestone.force_majeure_resolved`, `milestone.price_adjusted`, `contract.settled`, `contract.terminated`.
## Read models (issue #133)

| Event | Effect (same transaction as the dedupe row) |
|---|---|
| `contract.signed` | UPSERT `dim_contract` by `contract_id` |
| `milestone.settled` | INSERT `fact_milestone_performance` (`status` SETTLED, `delta_shortfall_amount` = locked - actual) |
| `milestone.cancelled_with_penalty` | INSERT `fact_milestone_performance` (`status` CANCELLED_WITH_PENALTY, amounts 0.00) |
| `milestone.force_majeure_resolved` | only `decision = APPROVED`: UPDATE `has_force_majeure`, or stage it in `pending_force_majeure_flag` when the fact row does not exist yet |

- A force-majeure approval arrives before the milestone ends, so the settled / cancelled handler first looks in
  `pending_force_majeure_flag`, sets `has_force_majeure` in the new row and deletes the staging row (design 2.4).
  The result is the same for any arrival order.
- The `fact_id` is the event id and `milestone_id` is UNIQUE, so a duplicate event (same id, or the same
  milestone under a new id) is never counted twice.
- A settlement and an approval of the same milestone can be consumed in parallel. Both handlers take a row lock
  on `milestone_projection_lock` (one row per milestone) as their first statement and read with `FOR UPDATE`, so
  they run one after the other and the flag is never lost, whichever commits first.
- Migration `V3__create_signed_and_milestone_facts.sql` is additive. Money columns are `DECIMAL(18,2)`;
  timestamps are `DATETIME(3)` in UTC.
- `milestone.cancelled_with_penalty` carries no `lockedAmount` (the contract only has `penaltyAmount`), so its
  fact stores 0.00 for locked, actual and shortfall instead of inventing money. Monthly aggregates must not
  read efficiency from those rows.

## Contract outcome facts (issue #148, matrix 26g)

| Event | Effect (same transaction as the dedupe row) |
|---|---|
| `contract.settled` | INSERT `fact_contract_settlement` (the breach-rate denominator; not derived from milestone facts) |
| `contract.terminated` | INSERT `fact_contract_termination` with `termination_type`, `requested_by`, `final_breaching_role`, `breach_reason_code`, `remedy_decision_id` |

| Acceptance criterion | How it is met | Test |
|---|---|---|
| `requestedBy` and `finalBreachingRole` are separate | Two columns, each copied from its own payload field; `requested_by` is never used to fill or infer the breaching role. | `contract-outcomes.spec.ts` "requestedBy and finalBreachingRole are separate", mirror case; `mysql-projections.spec.ts` |
| Mutual outcomes do not count as default | `terminationOutcome()` in `domain/projections.ts` is the one rule: only `TERMINATION_FOR_BREACH` with a final role is a default (`SELLER_BREACH` / `BUYER_BREACH`). Mutual exits are `MUTUAL_EXIT` even if a role is present; FM and activation failure are `NO_FAULT_EXIT`; `WITHDRAW_OFFER` (never signed) is outside every rate. It does not read `requestedBy`. | `contract-outcomes.spec.ts` "terminationOutcome", "every termination branch" |
| Replay is ignored | Same `eventId`: dedupe log. Same contract under a new `eventId`: `UNIQUE (contract_id)` on both fact tables, the insert is skipped. | `contract-outcomes.spec.ts` "replay is ignored", restart catch-up; `mysql-projections.spec.ts` |

- Migration `V4__create_contract_outcome_facts.sql` is additive (two new tables).
- The payload has no termination / settlement time, so the event's `occurredAt` is stored.
- Not in #148: the nightly `MonthlyAggregationJob` (design §3.4) and the API. They must bucket terminations
  with `terminationOutcome()` / `countsAsDefault()`.

To add a projection, implement `ProjectionHandler`, build it in `buildProjections`
(`infrastructure/persistence/projections.ts`) and provide its repository in `infrastructure/nest/projections.module.ts`;
Nest injects the resulting list (`PROJECTIONS` token) into the ingestion lifecycle.

## Admin reports (UC53, issue #272, D103)

`GET /api/v1/analytics/terminations?year=`, `/escrow-effectiveness?month=YYYY-MM`, `/force-majeure-trends?year=`
(`supplementary-services-api.yaml`, design §4). ADMIN only, no fallback: `infrastructure/http/auth.ts` checks
`X-Gateway-Secret` and `X-User-Role` (403 `GATEWAY_IDENTITY_REQUIRED` / `FORBIDDEN`). Each call groups the fact
tables of the period (`infrastructure/persistence/mysqlReports.ts`), nothing cached, no nightly job: a contract
settled a moment ago is in the report. The arithmetic is in `domain/reports.ts`: withdrawn offers counted apart
(D50), breach rate = breaches / (settled + seller + buyer breaches), mutual and no-fault exits outside it, rates
rounded half up to 4 decimals and `null` when there is nothing to divide, money as exact two-decimal strings.
Bad `year`/`month` is 400 `VALIDATION_ERROR`; before MySQL is reachable the reports answer 503.

## Retention of raw events (issue #853, data-governance §8)

At start-up and then every `EVENT_RETENTION_INTERVAL_MS` (24 h) the `DeleteExpiredEvents` use case deletes the rows of
`analytics_ingested_event` ingested more than `EVENT_RETENTION_YEARS` (2) ago, 1000 per transaction. Facts, dimensions
and the idempotency log stay. A value that is not a whole number of years stops the start-up.

## AML structuring scan (issue #271, design §3.5)

`AmlScanJob` (`infrastructure/amlScanJob.ts`) runs the `ScanAmlPatterns` use case at start-up and then every
`AML_SCAN_INTERVAL_MS` (24 h); `AML_SCAN_ENABLED=false` turns it off. One run is one transaction: the design query
(`infrastructure/persistence/mysqlAmlPatterns.ts`, `dim_contract` JOIN `fact_contract_settlement`) finds buyer-seller
pairs with at least 5 contracts of [475 000 000, 500 000 000) VND settled in [scan - 90 days, scan). A pair's
cluster is reported only when it holds a contract that no earlier report of the pair had (D106):
`aml_reported_contract` keeps every reported contract per pair, `aml_reported_pattern` one row per report. The
window slides every day, so a cluster that only lost its oldest contracts publishes nothing; a re-scan of the same
window (or two instances at once) publishes nothing; a new near-threshold contract publishes once with the whole
current cluster. A new pattern writes `analytics.structuring_pattern_detected` to
`event_outbox` in the same transaction; the outbox poller publishes it to the `agricontract.analytics` exchange
(every `OUTBOX_POLL_INTERVAL_MS`, 1 s) after commit. Analytics only detects and signals: reputation-service and
bank-service act on it. Their queues (`reputation-svc.` / `bank-svc.analytics.structuring_pattern_detected`) are
declared ahead by analytics, as each owner will declare them, so a pattern found before they consume it waits there.

## Validation

`infrastructure/messaging/eventContracts.ts` mirrors `contracts/events/golden-flow-events.yaml`: producer,
supported `eventVersion`, every payload field (required, format, enum) and no unknown fields. The fields the YAML
lists under `x-planned-properties` may be missing, and are checked when sent; so may the ones the code accepts before
the YAML lists them (`AHEAD_OF_YAML` in the test, today `signedAt` on `contract.settled`). Error messages name the
field and the rule, never the value. Date-times are checked field by field (a date such as 2026-02-30 is rejected;
`Date.parse` is not used) and unknown fields are detected with an own-property check.
`test/event-contracts.spec.ts` compares the rules with the YAML and runs the same valid and mutated payloads
(impossible dates, clock limits, extra fields such as `constructor`) through AJV (2020-12 + ajv-formats) compiled
from the frozen YAML and through the service; they must agree. `test/invalid-events.spec.ts` checks that an
invalid event goes to the DLQ without a landing row and without a dedup marker.

## Dead-letter queues

Each queue has a DLQ, whose messages the service moves to `dead_letter` for staff. Every `DLQ_MONITOR_INTERVAL_MS`
(30 s) a monitor logs a warning while dead letters wait for replay or park, and, with the queue name and depth, while
a DLQ holds messages not stored there (no message content).

## Shutdown

On SIGTERM/SIGINT: readiness goes false, the DLQ monitor and consumers stop, the HTTP server closes, the AML scan
and the outbox poller stop (waiting for a run or batch in progress), in-flight
deliveries (handler, retries and ack) get up to `SHUTDOWN_TIMEOUT_MS` (25 s) to finish, then the MySQL pool and
the RabbitMQ channels and connection are closed. Messages that did not finish stay unacked, are redelivered and
are deduplicated by `eventId`. Exit code 0 when everything drained, 1 after a timeout.

## Run

Requires MySQL 8 and RabbitMQ (same as `backend/docker-compose.yml`).

```bash
npm install          # also installs and builds ../shared/node-eventing
npm run build        # nest build -> dist/
npm run migrate      # creates analytics_idempotency_log and analytics_ingested_event (additive)
npm start            # nest start; health: GET http://localhost:8093/health
```

Environment: `SERVER_PORT` (8093), `DB_HOST`, `DB_PORT`, `DB_NAME` (`analytics_db`), `DB_USERNAME`, `DB_PASSWORD`,
`RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` (or `AMQP_URL`), `ANALYTICS_PREFETCH` (20),
`DLQ_MONITOR_INTERVAL_MS` (30000), `SHUTDOWN_TIMEOUT_MS` (25000), `GATEWAY_INTERNAL_SECRET` (empty: every report
request is refused), `AML_SCAN_ENABLED` (`true`), `AML_SCAN_INTERVAL_MS` (86400000), `OUTBOX_POLL_INTERVAL_MS` (1000),
`EVENT_RETENTION_YEARS` (2), `EVENT_RETENTION_INTERVAL_MS` (86400000).
If MySQL or RabbitMQ is down at startup the service keeps retrying; if the broker connection or the consume channel
drops it exits so the orchestrator restarts it (unacked messages are redelivered and deduped).

## Test

```bash
npm run typecheck
npm test             # Jest
```

`@agricontract/eventing` is ESM-only. At runtime the CommonJS app loads it through Node's `require(esm)` (Node >= 22.12). Jest
cannot do that, so `package.json` maps `@agricontract/eventing` to the library's TypeScript source and strips `.js` from its
relative imports, and `tsconfig.spec.json` compiles specs and that source to CommonJS (same setup as `notification-service`).

In-memory broker and database cover the wiring, validation, DLQ monitor and shutdown (including a handler that
never finishes). `test/mysql.spec.ts` runs the real transaction, dedupe and landing table against MySQL when
`ANALYTICS_TEST_MYSQL_URL` is set, e.g. `mysql://root:root@localhost:3306/analytics_test`. Each MySQL suite creates
its own empty database from that URL (the user needs CREATE / DROP), applies every migration and drops it
afterwards, so the suites do not depend on each other or on existing tables. `mysql-projections.spec.ts` also
runs two overlapping transactions (settlement and approval of one milestone) in both orders.
Not covered by an automated test: a live RabbitMQ broker (the in-memory broker follows its ack/nack/DLX behavior).
CI does not run the Node tests yet; that is tracked in #87.
