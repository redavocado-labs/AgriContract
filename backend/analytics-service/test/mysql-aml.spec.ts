/**
 * Issue #271 against a real MySQL: the design §3.5 query (band and window edges, JSON_ARRAYAGG), the primary key
 * of aml_reported_contract under concurrent scans and a shrinking window (D106), and the event landing in
 * event_outbox in the same transaction.
 * Runs only when ANALYTICS_TEST_MYSQL_URL is set, e.g. with the docker-compose MySQL:
 *   ANALYTICS_TEST_MYSQL_URL=mysql://root:password@localhost:3318/mysql npm test
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import mysql from 'mysql2/promise';
import { MysqlTransactionRunner, type MysqlConnectionLike } from '@agricontract/eventing';
import { ScanAmlPatterns } from '../src/application/usecase/scanAmlPatterns';
import {
  MysqlAmlClusterReader,
  MysqlEventOutbox,
  MysqlReportedPatternStore,
} from '../src/infrastructure/persistence/mysqlAmlPatterns';
import { toMysqlDateTime } from '../src/infrastructure/persistence/ingestedEventStore';
import { deepEqual } from './deepEqual';
import { createTestDatabase, type TestDatabase } from './mysqlTestDb';

const URL = process.env.ANALYTICS_TEST_MYSQL_URL;
const DAY = 24 * 60 * 60 * 1000;
const SCAN_AT = new Date('2026-11-29T01:00:00.000Z');

(URL ? describe : describe.skip)('real MySQL AmlPatternScanJob (ANALYTICS_TEST_MYSQL_URL)', () => {
  let pool: mysql.Pool;
  let runner: MysqlTransactionRunner;
  let testDb: TestDatabase;
  let scan: ScanAmlPatterns<MysqlConnectionLike>;

  beforeAll(async () => {
    testDb = await createTestDatabase(URL!);
    pool = mysql.createPool({ uri: testDb.url, connectionLimit: 4, dateStrings: true, timezone: 'Z' });
    runner = new MysqlTransactionRunner(pool);
    scan = new ScanAmlPatterns<MysqlConnectionLike>({
      transactions: runner,
      clusters: new MysqlAmlClusterReader(),
      reported: new MysqlReportedPatternStore(),
      outbox: new MysqlEventOutbox(),
    });
  });
  afterAll(async () => {
    await pool?.end();
    await testDb?.drop();
  });
  beforeEach(async () => {
    for (const t of ['dim_contract', 'fact_contract_settlement', 'aml_reported_pattern', 'aml_reported_contract', 'event_outbox']) {
      await pool.query(`DELETE FROM ${t}`);
    }
  });

  async function settle(pair: { buyerId: string; sellerId: string }, totalAmount: string, settledAt: Date): Promise<string> {
    const contractId = randomUUID();
    await pool.query(
      `INSERT INTO dim_contract (contract_id, commodity, buyer_id, seller_id, total_amount, signed_at) VALUES (?, 'COFFEE', ?, ?, ?, ?)`,
      [contractId, pair.buyerId, pair.sellerId, totalAmount, toMysqlDateTime(new Date(settledAt.getTime() - 30 * DAY))],
    );
    await pool.query(`INSERT INTO fact_contract_settlement (fact_id, contract_id, settled_at) VALUES (?, ?, ?)`, [
      randomUUID(),
      contractId,
      toMysqlDateTime(settledAt),
    ]);
    return contractId;
  }
  const pair = () => ({ buyerId: randomUUID(), sellerId: randomUUID() });
  const ago = (ms: number) => new Date(SCAN_AT.getTime() - ms);

  async function outbox(): Promise<Array<{ event_type: string; status: string; envelope: any }>> {
    const [rows] = await pool.query(`SELECT event_type, status, envelope FROM event_outbox ORDER BY id`);
    return rows as Array<{ event_type: string; status: string; envelope: any }>;
  }

  it('reads the band and window edges exactly as the design query', async () => {
    const p = pair();
    const counted = [
      await settle(p, '475000000.00', ago(90 * DAY)),
      await settle(p, '499999999.99', ago(DAY)),
      await settle(p, '490000000.00', ago(1)),
      await settle(p, '480000000.00', ago(30 * DAY)),
      await settle(p, '485000000.00', ago(60 * DAY)),
    ];
    await settle(p, '474999999.99', ago(DAY));
    await settle(p, '500000000.00', ago(DAY));
    await settle(p, '490000000.00', ago(90 * DAY + 1));
    await settle(p, '490000000.00', SCAN_AT);
    const short = pair();
    for (let i = 0; i < 4; i += 1) await settle(short, '490000000.00', ago(DAY));

    const result = await scan.run(SCAN_AT);

    assert.equal(result.published, 1);
    const rows = await outbox();
    assert.equal(rows.length, 1);
    assert.equal(rows[0]?.event_type, 'analytics.structuring_pattern_detected');
    assert.equal(rows[0]?.status, 'PENDING');
    const envelope = typeof rows[0]?.envelope === 'string' ? JSON.parse(rows[0].envelope) : rows[0]?.envelope;
    deepEqual(envelope.payload.contractIds, [...counted].sort());
    assert.equal(envelope.payload.nearThresholdCount, 5);
  });

  it('a second scan of the same window, and two scans at once, add nothing', async () => {
    const p = pair();
    for (let i = 1; i <= 5; i += 1) await settle(p, '490000000.00', ago(i * DAY));

    await Promise.all([scan.run(SCAN_AT), scan.run(SCAN_AT)]);
    await scan.run(SCAN_AT);

    assert.equal((await outbox()).length, 1);
    const [patterns] = await pool.query(`SELECT COUNT(*) AS c FROM aml_reported_pattern`);
    assert.equal(Number((patterns as Array<{ c: number }>)[0]?.c), 1);
    const [contracts] = await pool.query(`SELECT COUNT(*) AS c FROM aml_reported_contract`);
    assert.equal(Number((contracts as Array<{ c: number }>)[0]?.c), 5);
  });

  it('D106: a cluster that only lost its oldest contract to the window publishes nothing', async () => {
    const p = pair();
    const at = (monthDay: string) => new Date(`2026-${monthDay}T03:00:00.000Z`);
    for (const d of ['09-01', '09-15', '10-01', '10-15', '11-01', '11-15']) await settle(p, '490000000.00', at(d));

    assert.equal((await scan.run(at('11-20'))).published, 1);
    const shrunk = await scan.run(at('12-01'));

    assert.equal(shrunk.clusters, 1);
    assert.equal(shrunk.published, 0);
    assert.equal((await outbox()).length, 1);
    const [patterns] = await pool.query(`SELECT COUNT(*) AS c FROM aml_reported_pattern`);
    assert.equal(Number((patterns as Array<{ c: number }>)[0]?.c), 1);
  });

  it('a cluster that gains a contract is reported again with the whole cluster', async () => {
    const p = pair();
    for (let i = 1; i <= 5; i += 1) await settle(p, '490000000.00', ago(i * DAY));
    await scan.run(SCAN_AT);

    await settle(p, '491000000.00', ago(1000));
    await scan.run(SCAN_AT);

    const rows = await outbox();
    assert.equal(rows.length, 2);
    const second = typeof rows[1]?.envelope === 'string' ? JSON.parse(rows[1].envelope) : rows[1]?.envelope;
    assert.equal(second.payload.nearThresholdCount, 6);
  });
});
