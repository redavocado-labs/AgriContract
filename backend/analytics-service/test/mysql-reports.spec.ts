/**
 * The UC53 report queries against a real MySQL: grouping by commodity through dim_contract, the [from, to)
 * period bounds, the withdrawn offer without a dimension row, DECIMAL sums kept exact, the force-majeure
 * month grouping. Runs only when ANALYTICS_TEST_MYSQL_URL is set, e.g.
 *   ANALYTICS_TEST_MYSQL_URL=mysql://root:root@localhost:3306/analytics_test npm test
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import mysql from 'mysql2/promise';
import { getEscrowEffectiveness, getForceMajeureTrends, getTerminationReport } from '../src/application/usecase/getReports';
import { MysqlReportReader } from '../src/infrastructure/persistence/mysqlReports';
import { createTestDatabase, type TestDatabase } from './mysqlTestDb';
import { deepEqual } from './deepEqual';

const URL = process.env.ANALYTICS_TEST_MYSQL_URL;

(URL ? describe : describe.skip)('real MySQL reports (ANALYTICS_TEST_MYSQL_URL)', () => {
  let pool: mysql.Pool;
  let testDb: TestDatabase;
  let reader: MysqlReportReader;

  beforeAll(async () => {
    testDb = await createTestDatabase(URL!);
    pool = mysql.createPool({ uri: testDb.url, connectionLimit: 4, dateStrings: true, timezone: 'Z' });
    reader = new MysqlReportReader(() => pool);
  });
  afterAll(async () => {
    await pool?.end();
    await testDb?.drop();
  });
  beforeEach(async () => {
    for (const table of ['dim_contract', 'fact_milestone_performance', 'fact_contract_termination', 'fact_contract_settlement']) {
      await pool.query(`DELETE FROM ${table}`);
    }
  });

  const contract = async (commodity = 'COFFEE') => {
    const id = randomUUID();
    await pool.query(
      `INSERT INTO dim_contract (contract_id, commodity, buyer_id, seller_id, total_amount, signed_at)
       VALUES (?, ?, ?, ?, '100.00', '2026-01-01 00:00:00')`,
      [id, commodity, randomUUID(), randomUUID()],
    );
    return id;
  };
  const settle = (contractId: string, at: string) =>
    pool.query('INSERT INTO fact_contract_settlement (fact_id, contract_id, settled_at) VALUES (?, ?, ?)', [randomUUID(), contractId, at]);
  const terminate = (contractId: string, type: string, role: string | null, at: string) =>
    pool.query(
      `INSERT INTO fact_contract_termination (fact_id, contract_id, termination_type, requested_by, final_breaching_role, terminated_at)
       VALUES (?, ?, ?, 'BUYER', ?, ?)`,
      [randomUUID(), contractId, type, role, at],
    );
  const milestone = (contractId: string, locked: string, actual: string, fm: boolean, at: string) =>
    pool.query(
      `INSERT INTO fact_milestone_performance
         (fact_id, contract_id, milestone_id, status, locked_amount, actual_amount, delta_shortfall_amount, has_force_majeure, resolved_at)
       VALUES (?, ?, ?, 'SETTLED', ?, ?, ?, ?, ?)`,
      [randomUUID(), contractId, randomUUID(), locked, actual, (Number(locked) - Number(actual)).toFixed(2), fm, at],
    );

  it('terminations: in-year facts only, breach by final role (BUYER requested a seller breach), withdrawn offers apart', async () => {
    await settle(await contract(), '2026-03-01 10:00:00');
    await settle(await contract(), '2026-12-31 23:59:59.999');
    await settle(await contract(), '2027-01-01 00:00:00'); // next year, not counted
    await terminate(await contract(), 'TERMINATION_FOR_BREACH', 'SELLER', '2026-05-01 00:00:00');
    await terminate(await contract(), 'ACTIVATION_FAILURE', null, '2026-06-01 00:00:00');
    await terminate(await contract(), 'MUTUAL_REPLACEMENT', null, '2026-06-02 00:00:00');
    await terminate(randomUUID(), 'WITHDRAW_OFFER', null, '2026-02-01 00:00:00'); // never signed: no dim row
    await terminate(await contract(), 'TERMINATION_FOR_BREACH', 'BUYER', '2025-12-31 23:59:59'); // previous year

    deepEqual(await getTerminationReport(reader, '2026'), {
      year: 2026,
      withdrawnOffers: 1,
      data: [
        {
          commodity: 'COFFEE',
          totalSettled: 2,
          sellerBreaches: 1,
          buyerBreaches: 0,
          mutualExits: 1,
          noFaultExits: 1,
          sellerBreachRate: 0.3333,
          buyerBreachRate: 0,
        },
      ],
    });
  });

  it('escrow effectiveness: exact DECIMAL sums of the month, force-majeure shortfall apart', async () => {
    const c = await contract();
    await milestone(c, '3000000000.10', '2900000000.05', false, '2026-10-01 00:00:00');
    await milestone(c, '2000000000.00', '1950000000.00', true, '2026-10-31 23:59:59');
    await milestone(c, '999.00', '0.00', false, '2026-11-01 00:00:00'); // next month

    deepEqual(await getEscrowEffectiveness(reader, '2026-10'), {
      month: '2026-10',
      metrics: {
        milestoneCount: 2,
        totalLockedVolume: '5000000000.10',
        totalActualDisbursed: '4850000000.05',
        totalShortfallDelta: '150000000.05',
        escrowEfficiencyRate: 0.97,
        forceMajeureImpact: '50000000.00',
      },
    });
    deepEqual(await getEscrowEffectiveness(reader, '2026-01'), {
      month: '2026-01',
      metrics: {
        milestoneCount: 0,
        totalLockedVolume: '0.00',
        totalActualDisbursed: '0.00',
        totalShortfallDelta: '0.00',
        escrowEfficiencyRate: null,
        forceMajeureImpact: '0.00',
      },
    });
  });

  it('force majeure trends: grouped by month of resolution, only flagged milestones', async () => {
    const c = await contract();
    await milestone(c, '10.00', '5.00', true, '2026-09-03 00:00:00');
    await milestone(c, '10.00', '5.00', true, '2026-09-20 00:00:00');
    await milestone(c, '10.00', '5.00', true, '2026-10-01 00:00:00');
    await milestone(c, '10.00', '10.00', false, '2026-10-02 00:00:00');
    await milestone(c, '10.00', '5.00', true, '2025-09-02 00:00:00');

    deepEqual(await getForceMajeureTrends(reader, '2026'), {
      year: 2026,
      totalIncidents: 3,
      byCommodity: { COFFEE: 3 },
      byMonth: [
        { month: '2026-09', incidents: 2 },
        { month: '2026-10', incidents: 1 },
      ],
      peakMonths: ['2026-09'],
    });
  });
});
