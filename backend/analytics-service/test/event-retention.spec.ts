/**
 * Issue #853: raw events leave analytics_ingested_event two years after ingestion (data-governance §8), the facts and
 * the idempotency log stay. The SQL part runs only when ANALYTICS_TEST_MYSQL_URL is set, as in mysql-aml.spec.ts.
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import mysql from 'mysql2/promise';
import { MysqlTransactionRunner, type MysqlConnectionLike } from '@agricontract/eventing';
import { DeleteExpiredEvents } from '../src/application/usecase/deleteExpiredEvents';
import { loadConfig } from '../src/infrastructure/config';
import { MysqlIngestedEventStore, toMysqlDateTime } from '../src/infrastructure/persistence/ingestedEventStore';
import { deepEqual } from './deepEqual';
import { createTestDatabase, type TestDatabase } from './mysqlTestDb';

const URL = process.env.ANALYTICS_TEST_MYSQL_URL;
const NOW = new Date('2026-12-23T03:00:00.000Z');

describe('event retention configuration', () => {
  it('is two years, checked daily', () => {
    deepEqual(loadConfig({}).eventRetention, { years: 2, intervalMs: 86_400_000 });
    assert.equal(loadConfig({ EVENT_RETENTION_YEARS: '3' }).eventRetention.years, 3);
  });

  it.each(['0', '-1', '', 'two', '0.5', '100'])('refuses to start with %p years', (value) => {
    assert.throws(() => loadConfig({ EVENT_RETENTION_YEARS: value }), /EVENT_RETENTION_YEARS/);
  });
});

(URL ? describe : describe.skip)('real MySQL event retention (ANALYTICS_TEST_MYSQL_URL)', () => {
  let pool: mysql.Pool;
  let testDb: TestDatabase;

  beforeAll(async () => {
    testDb = await createTestDatabase(URL!);
    pool = mysql.createPool({ uri: testDb.url, connectionLimit: 4, dateStrings: true, timezone: 'Z' });
  });
  afterAll(async () => {
    await pool?.end();
    await testDb?.drop();
  });
  beforeEach(async () => {
    await pool.query('DELETE FROM analytics_ingested_event');
  });

  const retention = (batchSize?: number) =>
    new DeleteExpiredEvents<MysqlConnectionLike>({
      transactions: new MysqlTransactionRunner(pool),
      events: new MysqlIngestedEventStore(),
      retentionYears: 2,
      ...(batchSize ? { batchSize } : {}),
    });

  async function ingest(receivedAt: string, occurredAt = receivedAt): Promise<string> {
    const id = randomUUID();
    await pool.query(
      `INSERT INTO analytics_ingested_event
         (event_id, event_type, event_version, producer, aggregate_id, occurred_at, payload, received_at)
       VALUES (?, 'contract.signed', 1, 'contract-service', 'c', ?, '{}', ?)`,
      [id, toMysqlDateTime(new Date(occurredAt)), toMysqlDateTime(new Date(receivedAt))],
    );
    return id;
  }

  async function ids(table = 'analytics_ingested_event'): Promise<string[]> {
    const [rows] = await pool.query(`SELECT event_id FROM ${table}`);
    return (rows as Array<{ event_id: string }>).map((r) => r.event_id).sort();
  }

  it('a row one day past retention is gone, one day before stays, the boundary itself stays', async () => {
    await ingest('2024-12-22T03:00:00.000Z');
    await ingest('2024-12-23T02:59:59.999Z');
    const kept = [
      await ingest('2024-12-23T03:00:00.000Z'),
      await ingest('2024-12-24T03:00:00.000Z'),
      await ingest('2026-12-23T02:00:00.000Z', '2020-01-01T00:00:00.000Z'), // ingested today, whenever it happened
    ];

    const result = await retention().run(NOW);

    deepEqual(result, { receivedBefore: new Date('2024-12-23T03:00:00.000Z'), deleted: 2 });
    deepEqual(await ids(), kept.sort());
  });

  it('works through more rows than one batch, also when they fill the last batch exactly', async () => {
    for (let i = 0; i < 6; i += 1) await ingest('2024-01-01T00:00:00.000Z');
    const kept = await ingest('2026-01-01T00:00:00.000Z');

    assert.equal((await retention(3).run(NOW)).deleted, 6);
    deepEqual(await ids(), [kept]);
    assert.equal((await retention(3).run(NOW)).deleted, 0);
  });

  it('the facts and the idempotency log of a deleted event stay', async () => {
    const id = await ingest('2024-01-01T00:00:00.000Z');
    await pool.query(
      `INSERT INTO analytics_idempotency_log (consumer_name, event_id, event_type) VALUES ('x', ?, 'contract.signed')`,
      [id],
    );
    await pool.query(
      `INSERT INTO fact_contract_settlement (fact_id, contract_id, settled_at) VALUES (?, ?, '2024-01-01 00:00:00')`,
      [randomUUID(), randomUUID()],
    );

    await retention().run(NOW);

    deepEqual(await ids(), []);
    deepEqual(await ids('analytics_idempotency_log'), [id]);
    const [facts] = await pool.query('SELECT COUNT(*) AS c FROM fact_contract_settlement');
    assert.equal(Number((facts as Array<{ c: number }>)[0]?.c), 1);
  });
});
