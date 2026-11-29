/**
 * Issue #271 wiring: publish topology (analytics exchange + consumer queues declared ahead), the outbox poller
 * routing the event to reputation-service and bank-service, the scheduler, configuration and shutdown order.
 *
 * "Analytics outage does not affect transactions": the scan reads only analytics' own tables and writes only to
 * its own outbox; core services never wait for it, and an event detected while its consumers are not running yet
 * waits in their durable queues.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { OutboxPoller, type OutboxRow, type OutboxStore, type PublishMessage } from '@agricontract/eventing';
import { ScanAmlPatterns, STRUCTURING_PATTERN_DETECTED, type ScanResult } from '../src/application/usecase/scanAmlPatterns';
import { scanWindow } from '../src/domain/amlPattern';
import { AmlScanJob } from '../src/infrastructure/amlScanJob';
import { loadConfig } from '../src/infrastructure/config';
import { gracefulShutdown } from '../src/infrastructure/lifecycle';
import {
  ANALYTICS_EXCHANGE,
  QUEUES_DECLARED_AHEAD,
  declarePublishTopology,
} from '../src/infrastructure/messaging/topology';
import { deepEqual } from './deepEqual';
import {
  FakeBroker,
  InMemoryAmlClusters,
  InMemoryDb,
  InMemoryOutbox,
  InMemoryReportedPatterns,
  recordingLogger,
  silentLogger,
  type FakeTx,
} from './fakes';

const EVENT = 'analytics.structuring_pattern_detected';

describe('publish topology', () => {
  it('declares the analytics exchange like the Java services (topic, durable, not auto-delete)', async () => {
    const broker = new FakeBroker();
    await declarePublishTopology(broker);
    deepEqual(broker.exchanges.get(ANALYTICS_EXCHANGE), { type: 'topic', options: { durable: true, autoDelete: false } });
    assert.equal(ANALYTICS_EXCHANGE, 'agricontract.analytics');
  });

  it('declares the queues of reputation-service and bank-service exactly as their owners name them', async () => {
    const broker = new FakeBroker();
    await declarePublishTopology(broker);
    for (const [queue, dlx] of [
      ['reputation-svc.analytics.structuring_pattern_detected', 'agricontract.reputation.dlx'],
      ['bank-svc.analytics.structuring_pattern_detected', 'agricontract.bank.dlx'],
    ] as const) {
      deepEqual(broker.queues.get(queue)?.options, { durable: true, arguments: { 'x-dead-letter-exchange': dlx } });
      deepEqual(broker.queues.get(`${queue}.dlq`)?.options, { durable: true });
      assert.equal(broker.exchanges.get(dlx)?.type, 'direct');
      assert.ok(broker.bindings.some((b) => b.queue === queue && b.exchange === ANALYTICS_EXCHANGE && b.key === EVENT));
      assert.ok(broker.bindings.some((b) => b.queue === `${queue}.dlq` && b.exchange === dlx && b.key === EVENT));
    }
  });

  it('the declared-ahead consumers are the x-consumers of the frozen contract', () => {
    const yaml = readFileSync(resolve(__dirname, '../../../contracts/events/golden-flow-events.yaml'), 'utf8');
    const block = yaml.slice(yaml.indexOf(`eventType: {const: ${EVENT}}`));
    const consumers = /x-consumers: \[([^\]]*)\]/.exec(block)![1]!.split(',').map((c) => c.trim());
    deepEqual(
      QUEUES_DECLARED_AHEAD.map((q) => q.queue.split('-svc.')[0] + '-service').sort(),
      [...consumers].sort(),
    );
  });

  it('declaring twice is a no-op (safe on every restart)', async () => {
    const broker = new FakeBroker();
    await declarePublishTopology(broker);
    const bindings = broker.bindings.length;
    await declarePublishTopology(broker);
    assert.equal(broker.bindings.length, bindings);
  });
});

/** event_outbox over an array, for the real OutboxPoller of @agricontract/eventing. */
class ArrayOutboxStore implements OutboxStore<FakeTx> {
  rows: Array<OutboxRow & { status: 'PENDING' | 'PUBLISHED' }> = [];
  constructor(private readonly db: InMemoryDb) {}
  async insert(): Promise<void> {}
  async claimPending(): Promise<OutboxRow[]> {
    for (const envelope of this.db.committed.outbox) {
      if (!this.rows.some((r) => r.eventId === envelope.eventId)) {
        this.rows.push({ id: this.rows.length + 1, eventId: envelope.eventId, eventType: envelope.eventType, aggregateId: envelope.aggregateId, envelope, attempts: 0, status: 'PENDING' });
      }
    }
    return this.rows.filter((r) => r.status === 'PENDING');
  }
  async markPublished(_tx: FakeTx, id: number): Promise<void> {
    this.rows.find((r) => r.id === id)!.status = 'PUBLISHED';
  }
  async recordFailure(): Promise<void> {}
  async countPendingOlderThan(): Promise<number> {
    return 0;
  }
}

describe('scan -> outbox -> broker', () => {
  it('a detected pattern reaches the reputation and bank queues while neither consumer runs, once', async () => {
    const broker = new FakeBroker();
    await declarePublishTopology(broker);
    const db = new InMemoryDb();
    const scanAt = new Date('2026-11-29T01:00:00.000Z');
    const pair = { buyerId: '11111111-1111-4111-8111-111111111111', sellerId: '22222222-2222-4222-8222-222222222222' };
    for (let i = 1; i <= 5; i += 1) {
      const contractId = `00000000-0000-4000-8000-00000000000${i}`;
      db.committed.dimContract.push({ contractId, commodity: 'COFFEE', ...pair, totalAmount: '490000000.00', signedAt: new Date('2026-08-01T00:00:00Z') });
      db.committed.contractSettlements.push({ factId: `f${i}`, contractId, settledAt: new Date(scanAt.getTime() - i * 86_400_000) });
    }
    const scan = new ScanAmlPatterns<FakeTx>({
      transactions: db,
      clusters: new InMemoryAmlClusters(),
      reported: new InMemoryReportedPatterns(),
      outbox: new InMemoryOutbox(),
    });
    const published: PublishMessage[] = [];
    const poller = new OutboxPoller<FakeTx>({
      store: new ArrayOutboxStore(db),
      transactions: db,
      publisher: {
        publish: async (m) => {
          published.push(m);
          broker.publish(m.exchange, m.routingKey, m.body, m.messageId);
        },
      },
      exchange: ANALYTICS_EXCHANGE,
      logger: silentLogger,
    });

    await scan.run(scanAt);
    await scan.run(scanAt);
    await poller.pollOnce();
    await poller.pollOnce();

    assert.equal(published.length, 1);
    assert.equal(published[0]?.routingKey, STRUCTURING_PATTERN_DETECTED);
    for (const { queue } of QUEUES_DECLARED_AHEAD) {
      const messages = broker.queues.get(queue)!.messages;
      assert.equal(messages.length, 1, queue);
      assert.equal(JSON.parse(messages[0]!.content.toString()).payload.buyerId, pair.buyerId);
    }
  });

  it('the scan touches only analytics tables and calls no other service', () => {
    const src = (f: string) => readFileSync(resolve(__dirname, '../src', f), 'utf8');
    for (const file of ['application/usecase/scanAmlPatterns.ts', 'infrastructure/persistence/mysqlAmlPatterns.ts', 'infrastructure/amlScanJob.ts']) {
      assert.doesNotMatch(src(file), /\bfetch\(|https?:\/\/|http\.request/, file);
    }
    const tables = [...src('infrastructure/persistence/mysqlAmlPatterns.ts').matchAll(/(?:FROM|JOIN|INTO)\s+([a-z_]+)/g)].map((m) => m[1]);
    deepEqual([...new Set(tables)].sort(), ['aml_reported_contract', 'aml_reported_pattern', 'dim_contract', 'fact_contract_settlement']);
  });
});

describe('AmlScanJob scheduler', () => {
  const result = (scanAt: Date): ScanResult => ({ window: scanWindow(scanAt), clusters: 0, published: 0 });

  it('a run still going is not overlapped by the next tick', async () => {
    let calls = 0;
    let release!: () => void;
    const job = new AmlScanJob(
      {
        run: async (scanAt) => {
          calls += 1;
          await new Promise<void>((r) => (release = r));
          return result(scanAt);
        },
      },
      { intervalMs: 60_000, logger: silentLogger },
    );

    const first = job.tick();
    const second = job.tick();
    release();
    await Promise.all([first, second]);

    assert.equal(calls, 1);
  });

  it('a failed run is logged, never thrown, and the next tick runs again', async () => {
    const logger = recordingLogger();
    let calls = 0;
    const job = new AmlScanJob(
      {
        run: async (scanAt) => {
          calls += 1;
          if (calls === 1) throw new Error('MySQL unavailable');
          return result(scanAt);
        },
      },
      { intervalMs: 60_000, logger },
    );

    await job.tick();
    await job.tick();

    assert.equal(calls, 2);
    assert.ok(logger.entries.some((e) => e.level === 'error' && /AML pattern scan failed/.test(e.msg)));
    assert.ok(logger.entries.some((e) => e.level === 'info' && /AML pattern scan completed/.test(e.msg)));
  });

  it('start runs at once; stop waits for the run in progress', async () => {
    let finished = false;
    const job = new AmlScanJob(
      {
        run: async (scanAt) => {
          await new Promise((r) => setTimeout(r, 20));
          finished = true;
          return result(scanAt);
        },
      },
      { intervalMs: 60_000, logger: silentLogger },
    );

    job.start();
    await job.stop();

    assert.equal(finished, true);
  });
});

describe('configuration and shutdown', () => {
  it('scan runs daily by default and can be disabled; outbox polls every second', () => {
    const c = loadConfig({});
    deepEqual(c.amlScan, { enabled: true, intervalMs: 86_400_000 });
    assert.equal(c.outboxPollIntervalMs, 1000);
    deepEqual(loadConfig({ AML_SCAN_ENABLED: 'false', AML_SCAN_INTERVAL_MS: '3600000' }).amlScan, { enabled: false, intervalMs: 3_600_000 });
  });

  it('shutdown stops the scan and the poller before MySQL and RabbitMQ are closed', async () => {
    const order: string[] = [];
    await gracefulShutdown(
      {
        markNotReady: () => void order.push('not-ready'),
        stopMonitor: () => void order.push('stop-monitor'),
        stopConsuming: async () => void order.push('stop-consuming'),
        stopHttp: async () => void order.push('stop-http'),
        stopBackgroundWork: async () => void order.push('stop-aml-and-outbox'),
        awaitIdle: async () => true,
        closeDatabase: async () => void order.push('close-db'),
        closeBroker: async () => void order.push('close-broker'),
      },
      { logger: silentLogger, timeoutMs: 100 },
    );
    assert.ok(order.indexOf('stop-aml-and-outbox') < order.indexOf('close-db'));
    assert.ok(order.indexOf('stop-aml-and-outbox') > order.indexOf('stop-consuming'));
  });
});
