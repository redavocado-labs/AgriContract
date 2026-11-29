/**
 * Issue #271: AmlPatternScanJob (analytics-service-phase2-design.md §3.5). The use case runs on the in-memory
 * database; the SQL of the MySQL adapter is checked against real MySQL in mysql-aml.spec.ts.
 *
 * Acceptance criteria:
 *  - job is idempotent per scan window;
 *  - event publishes once per detected pattern;
 *  - analytics outage does not affect transactions (the event goes through the outbox; nothing here calls a
 *    core service, see also the outbox/topology tests).
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import Ajv2020Module from 'ajv/dist/2020.js';
import addFormatsModule from 'ajv-formats';
import yaml from 'js-yaml';
import { validateEnvelope, type EventEnvelope } from '@agricontract/eventing';
import {
  ANALYTICS_PRODUCER,
  STRUCTURING_PATTERN_DETECTED,
  ScanAmlPatterns,
} from '../src/application/usecase/scanAmlPatterns';
import { patternKey, scanWindow } from '../src/domain/amlPattern';
import { deepEqual } from './deepEqual';
import { InMemoryAmlClusters, InMemoryDb, InMemoryOutbox, InMemoryReportedPatterns, type FakeTx } from './fakes';

const DAY = 24 * 60 * 60 * 1000;
const SCAN_AT = new Date('2026-11-29T01:00:00.000Z');
const NEAR = '490000000.00';

// ---- the frozen event schema, compiled with AJV ----
const catalog = yaml.load(
  readFileSync(join(resolve(__dirname, '../../..'), 'contracts/events/golden-flow-events.yaml'), 'utf8'),
) as { $defs: Record<string, any> };
const eventDef = Object.values(catalog.$defs).find(
  (d) => d?.allOf?.[1]?.properties?.eventType?.const === STRUCTURING_PATTERN_DETECTED,
).allOf[1];
const Ajv2020 = ((Ajv2020Module as unknown as { default?: unknown }).default ?? Ajv2020Module) as new (
  opts: object,
) => { compile(schema: object): ((data: unknown) => boolean) & { errors?: unknown } };
const addFormats = ((addFormatsModule as unknown as { default?: unknown }).default ?? addFormatsModule) as (ajv: unknown) => void;
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
const validPayload = ajv.compile({
  $schema: 'https://json-schema.org/draft/2020-12/schema',
  $defs: catalog.$defs,
  ...eventDef.properties.payload,
});

// ---- helpers ----
function setup() {
  const db = new InMemoryDb();
  const outbox = new InMemoryOutbox();
  const scan = new ScanAmlPatterns<FakeTx>({
    transactions: db,
    clusters: new InMemoryAmlClusters(),
    reported: new InMemoryReportedPatterns(),
    outbox,
  });
  return { db, outbox, scan };
}

/** A contract of the pair, settled `daysAgo` before SCAN_AT. Returns its id. */
function settle(db: InMemoryDb, pair: { buyerId: string; sellerId: string }, totalAmount: string, settledAt: Date): string {
  const contractId = randomUUID();
  db.committed.dimContract.push({ contractId, commodity: 'COFFEE', ...pair, totalAmount, signedAt: new Date(settledAt.getTime() - 30 * DAY) });
  db.committed.contractSettlements.push({ factId: randomUUID(), contractId, settledAt });
  return contractId;
}

function daysAgo(days: number): Date {
  return new Date(SCAN_AT.getTime() - days * DAY);
}

function pair() {
  return { buyerId: randomUUID(), sellerId: randomUUID() };
}

/** `count` near-threshold contracts of the pair, settled 10, 20, 30 ... days before SCAN_AT. */
function cluster(db: InMemoryDb, p: { buyerId: string; sellerId: string }, count = 5): string[] {
  return Array.from({ length: count }, (_, i) => settle(db, p, NEAR, daysAgo(10 * (i + 1))));
}

function events(db: InMemoryDb): EventEnvelope[] {
  return db.committed.outbox;
}

describe('AmlPatternScanJob: detection (design §3.5)', () => {
  it('reports a pair with 5 near-threshold contracts settled in the last 90 days, payload as in the frozen contract', async () => {
    const { db, scan } = setup();
    const p = pair();
    const ids = cluster(db, p);

    const result = await scan.run(SCAN_AT);

    assert.equal(result.clusters, 1);
    assert.equal(result.published, 1);
    const [event] = events(db);
    assert.ok(event);
    assert.equal(validateEnvelope(event).valid, true);
    assert.equal(event.eventType, STRUCTURING_PATTERN_DETECTED);
    assert.equal(event.producer, ANALYTICS_PRODUCER);
    deepEqual(event.payload, {
      buyerId: p.buyerId,
      sellerId: p.sellerId,
      contractIds: [...ids].sort(),
      nearThresholdCount: 5,
      windowStart: '2026-08-31T01:00:00.000Z',
      windowEnd: '2026-11-29T01:00:00.000Z',
      detectedAt: '2026-11-29T01:00:00.000Z',
    });
    assert.ok(validPayload(event.payload), JSON.stringify(validPayload.errors));
    const [row] = db.committed.reportedPatterns;
    assert.equal(row?.eventId, event.eventId);
    assert.equal(row?.patternId, event.aggregateId);
  });

  it('does not report 4 contracts: below the minimum count', async () => {
    const { db, scan } = setup();
    cluster(db, pair(), 4);

    deepEqual(await scan.run(SCAN_AT), { window: scanWindow(SCAN_AT), clusters: 0, published: 0 });
    deepEqual(events(db), []);
  });

  it('band is [475 000 000, 500 000 000): the lower edge counts, the threshold itself does not', async () => {
    const { db, scan } = setup();
    const inside = pair();
    for (const amount of ['475000000.00', '480000000.00', '490000000.00', '499999999.99', '499000000.00']) {
      settle(db, inside, amount, daysAgo(5));
    }
    const outside = pair();
    for (const amount of ['474999999.99', '500000000.00', '600000000.00', '120000000.00', '500000000.01']) {
      settle(db, outside, amount, daysAgo(5));
    }

    await scan.run(SCAN_AT);

    deepEqual(events(db).map((e) => e.payload.buyerId), [inside.buyerId]);
  });

  it('window is the 90 days before the scan: settled exactly 90 days ago counts, earlier or after the scan does not', async () => {
    const { db, scan } = setup();
    const p = pair();
    const counted = [settle(db, p, NEAR, daysAgo(90)), ...cluster(db, p, 4)];
    settle(db, p, NEAR, new Date(daysAgo(90).getTime() - 1));
    settle(db, p, NEAR, SCAN_AT);

    await scan.run(SCAN_AT);

    deepEqual(events(db)[0]?.payload.contractIds, [...counted].sort());
  });

  it('counts per buyer-seller pair: the same buyer with different sellers is not one cluster', async () => {
    const { db, scan } = setup();
    const buyerId = randomUUID();
    for (let i = 0; i < 5; i += 1) settle(db, { buyerId, sellerId: randomUUID() }, NEAR, daysAgo(5));

    await scan.run(SCAN_AT);

    deepEqual(events(db), []);
  });
});

describe('AmlPatternScanJob: idempotent per scan window', () => {
  it('running the same window again publishes nothing more', async () => {
    const { db, scan } = setup();
    cluster(db, pair());

    await scan.run(SCAN_AT);
    const again = await scan.run(SCAN_AT);

    assert.equal(again.clusters, 1);
    assert.equal(again.published, 0);
    assert.equal(events(db).length, 1);
    assert.equal(db.committed.reportedPatterns.length, 1);
  });

  it('the next daily scan still sees the same cluster and publishes nothing more', async () => {
    const { db, scan } = setup();
    cluster(db, pair());

    await scan.run(SCAN_AT);
    await scan.run(new Date(SCAN_AT.getTime() + DAY));

    assert.equal(events(db).length, 1);
  });

  it('two scans at the same time publish once', async () => {
    const { db, scan } = setup();
    cluster(db, pair());

    await Promise.all([scan.run(SCAN_AT), scan.run(SCAN_AT)]);

    assert.equal(events(db).length, 1);
  });

  it('a failure before commit leaves neither the pattern nor the event, so the next run reports it', async () => {
    const db = new InMemoryDb();
    cluster(db, pair());
    const failing = new ScanAmlPatterns<FakeTx>({
      transactions: db,
      clusters: new InMemoryAmlClusters(),
      reported: new InMemoryReportedPatterns(),
      outbox: { enqueue: async () => Promise.reject(new Error('outbox insert failed')) },
    });

    await assert.rejects(failing.run(SCAN_AT), /outbox insert failed/);
    deepEqual(db.committed.reportedPatterns, []);

    const { scan } = { scan: new ScanAmlPatterns<FakeTx>({
      transactions: db,
      clusters: new InMemoryAmlClusters(),
      reported: new InMemoryReportedPatterns(),
      outbox: new InMemoryOutbox(),
    }) };
    assert.equal((await scan.run(SCAN_AT)).published, 1);
  });
});

describe('AmlPatternScanJob: once per detected pattern', () => {
  it('a cluster that gains a near-threshold contract is a new pattern: one more event with the whole cluster', async () => {
    const { db, scan } = setup();
    const p = pair();
    const ids = cluster(db, p);
    await scan.run(SCAN_AT);

    const later = new Date(SCAN_AT.getTime() + DAY);
    ids.push(settle(db, p, NEAR, new Date(later.getTime() - 1000)));
    await scan.run(later);
    await scan.run(later);

    assert.equal(events(db).length, 2);
    deepEqual(events(db)[1]?.payload.contractIds, [...ids].sort());
    assert.equal(events(db)[1]?.payload.nearThresholdCount, 6);
  });

  it('each pair is its own pattern', async () => {
    const { db, scan } = setup();
    const a = pair();
    const b = pair();
    cluster(db, a);
    cluster(db, b);

    const result = await scan.run(SCAN_AT);

    assert.equal(result.published, 2);
    deepEqual(new Set(events(db).map((e) => e.payload.buyerId)), new Set([a.buyerId, b.buyerId]));
  });

  it('the pattern key ignores the order of the contract ids', () => {
    const p = pair();
    const ids = [randomUUID(), randomUUID(), randomUUID()];
    assert.equal(patternKey({ ...p, contractIds: ids }), patternKey({ ...p, contractIds: [...ids].reverse() }));
    assert.notEqual(patternKey({ ...p, contractIds: ids }), patternKey({ ...p, contractIds: ids.slice(1) }));
  });
});
