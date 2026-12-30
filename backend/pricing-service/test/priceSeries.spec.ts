/**
 * #902: getPriceHistory, listPriceOverview and listPriceIngestionFailures, through the real
 * controllers and guard, checked against supplementary-services-api.yaml; then the MySQL queries
 * on a real database when PRICING_TEST_MYSQL_URL is set (as CI does).
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import Ajv2020Module from 'ajv/dist/2020.js';
import addFormatsModule from 'ajv-formats';
import yaml from 'js-yaml';
import mysql from 'mysql2/promise';
import { percentChange } from '../src/application/usecase/readPriceSeries';
import type { NewPriceRow } from '../src/domain/priceHistoryRepository';
import type { PriceQuote } from '../src/domain/priceQuote';
import { applyMigrations } from '../src/infrastructure/persistence/migrate';
import { MysqlPriceHistoryRepository, createMysqlPool } from '../src/infrastructure/persistence/mysqlPriceHistoryRepository';
import { GATEWAY_SECRET } from './fakes';
import { startApp, type TestApp } from './testApp';
import { deepEqual } from './deepEqual';

const contract = yaml.load(
  readFileSync(join(resolve(__dirname, '../../..'), 'contracts/events/supplementary-services-api.yaml'), 'utf8'),
) as { components: { schemas: Record<string, object> }; paths: Record<string, Record<string, { operationId: string }>> };
const Ajv2020 = ((Ajv2020Module as unknown as { default?: unknown }).default ?? Ajv2020Module) as new (
  opts: object,
) => { addSchema(s: object, key: string): void; compile(s: object): ((d: unknown) => boolean) & { errors?: unknown } };
const addFormats = ((addFormatsModule as unknown as { default?: unknown }).default ?? addFormatsModule) as (a: unknown) => void;
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
const schema = (name: string) => ajv.compile(contract.components.schemas[name]!);
const historyOk = schema('PriceHistory');
const overviewOk = ajv.compile({ type: 'array', items: contract.components.schemas.PriceOverviewRow });
const failuresOk = schema('PriceIngestionFailurePage');

const ROBUSTA = 'Cà phê Robusta nhân xô';
let seq = 0;
function quote(overrides: Partial<PriceQuote>): NewPriceRow {
  seq += 1;
  return {
    quote: {
      id: randomUUID(),
      commodity: 'COFFEE',
      itemName: ROBUSTA,
      itemSlug: 'ca-phe-robusta-nhan-xo',
      province: 'Đắk Lắk',
      provinceSlug: 'dak-lak',
      price: '100000.00',
      source: 'OPERATOR_MANUAL',
      capturedAt: '2026-10-10',
      ingestedAt: `2026-10-10T01:00:00.${String(seq).padStart(3, '0')}Z`,
      referenceSource: 'test',
      reason: 'test',
      recordedBy: 'op-1',
      ...overrides,
    },
    idempotencyKey: `k-${seq}`,
    requestHash: 'h',
  };
}

const get = async (app: TestApp, path: string, headers: Record<string, string> = {}) => {
  const res = await fetch(`${app.baseUrl}${path}`, { headers });
  return { status: res.status, json: (await res.json()) as any };
};
const staff = (role: string) => ({ 'X-Gateway-Secret': GATEWAY_SECRET, 'X-User-Id': 'u-1', 'X-User-Role': role });

describe('#902 price series (supplementary-services-api.yaml)', () => {
  let app: TestApp;
  beforeEach(async () => {
    app = await startApp(); // now = 2026-10-12 12:00 Vietnam time
  });
  afterEach(() => app.close());

  it('the three operations are the contract paths, owned by pricing-service', () => {
    assert.equal(contract.paths['/api/v1/prices/{commodity}/{province}/history']!.get!.operationId, 'getPriceHistory');
    assert.equal(contract.paths['/api/v1/prices/overview']!.get!.operationId, 'listPriceOverview');
    assert.equal(contract.paths['/api/v1/admin/prices/ingestion-failures']!.get!.operationId, 'listPriceIngestionFailures');
  });

  describe('GET /api/v1/prices/COFFEE/{province}/history', () => {
    it('one point per day (the latest ingested), oldest first, within the last `days` days', async () => {
      app.repo.rows.push(
        quote({ capturedAt: '2026-09-12', price: '90000.00' }), // 31 days before today: outside 30
        quote({ capturedAt: '2026-09-13', price: '91000.00' }), // first day of the 30-day window
        quote({ capturedAt: '2026-10-10', price: '99000.00', ingestedAt: '2026-10-10T01:00:00.000Z' }),
        quote({ capturedAt: '2026-10-10', price: '100500.00', ingestedAt: '2026-10-10T09:00:00.000Z' }),
        quote({ capturedAt: '2026-10-12', price: '101000.00' }),
      );
      const res = await get(app, '/api/v1/prices/COFFEE/dak-lak/history');

      assert.equal(res.status, 200);
      assert.ok(historyOk(res.json), JSON.stringify(historyOk.errors));
      deepEqual(res.json, {
        commodity: 'COFFEE',
        province: 'Đắk Lắk',
        itemName: ROBUSTA,
        points: [
          { date: '2026-09-13', price: '91000.00' },
          { date: '2026-10-10', price: '100500.00' },
          { date: '2026-10-12', price: '101000.00' },
        ],
      });
      const year = await get(app, '/api/v1/prices/COFFEE/dak-lak/history?days=365&item=ca-phe-robusta-nhan-xo');
      assert.equal(year.json.points.length, 4);
    });

    it('a series with no price in the window is 200 with no points', async () => {
      app.repo.rows.push(quote({ capturedAt: '2026-01-01' }));
      const res = await get(app, '/api/v1/prices/COFFEE/dak-lak/history');
      assert.equal(res.status, 200);
      deepEqual(res.json.points, []);
    });

    it('404 PRICE_NOT_FOUND for an unknown province, another commodity, or several items without ?item=', async () => {
      app.repo.rows.push(quote({}), quote({ itemName: 'Cà phê Arabica', itemSlug: 'ca-phe-arabica' }));
      for (const path of [
        '/api/v1/prices/COFFEE/lam-dong/history',
        '/api/v1/prices/PEPPER/dak-lak/history',
        '/api/v1/prices/COFFEE/dak-lak/history',
        '/api/v1/prices/COFFEE/dak-lak/history?item=ca-phe-other',
      ]) {
        const res = await get(app, path);
        assert.equal(res.status, 404, path);
        assert.equal(res.json.code, 'PRICE_NOT_FOUND');
      }
    });

    it('400 for days outside 30, 90, 365', async () => {
      app.repo.rows.push(quote({}));
      for (const days of ['7', '30.0', 'abc']) {
        const res = await get(app, `/api/v1/prices/COFFEE/dak-lak/history?days=${days}`);
        assert.equal(res.status, 400, days);
      }
    });
  });

  describe('GET /api/v1/prices/overview', () => {
    it('latest price of every series with its 30 day change; null without a price 30+ days before', async () => {
      app.repo.rows.push(
        quote({ capturedAt: '2026-09-05', price: '80000.00' }),
        quote({ capturedAt: '2026-09-10', price: '90000.00' }), // latest on or before 2026-09-10
        quote({ capturedAt: '2026-10-10', price: '99000.00' }),
        quote({ province: 'Lâm Đồng', provinceSlug: 'lam-dong', capturedAt: '2026-10-11', price: '95000.00' }),
      );
      const res = await get(app, '/api/v1/prices/overview?commodity=COFFEE');

      assert.equal(res.status, 200);
      assert.ok(overviewOk(res.json), JSON.stringify(overviewOk.errors));
      deepEqual(res.json, [
        { province: 'Đắk Lắk', itemName: ROBUSTA, price: '99000.00', capturedAt: '2026-10-10', changePercent30d: 10 },
        { province: 'Lâm Đồng', itemName: ROBUSTA, price: '95000.00', capturedAt: '2026-10-11', changePercent30d: null },
      ]);
    });

    it('400 without commodity=COFFEE', async () => {
      assert.equal((await get(app, '/api/v1/prices/overview')).status, 400);
      assert.equal((await get(app, '/api/v1/prices/overview?commodity=PEPPER')).status, 400);
    });

    it('rounds the change to 2 decimals', () => {
      assert.equal(percentChange('90000.00', '91000.00'), 1.11);
      assert.equal(percentChange('100.00', '50.00'), -50);
    });
  });

  describe('GET /api/v1/admin/prices/ingestion-failures', () => {
    const path = '/api/v1/admin/prices/ingestion-failures';
    beforeEach(() => {
      app.repo.failureRows = [
        { id: randomUUID(), commodity: 'COFFEE', failureReason: 'VNSAT table changed', detectedAt: '2026-10-01T00:00:00.000Z' },
        { id: randomUUID(), commodity: 'COFFEE', failureReason: 'timeout', detectedAt: '2026-10-11T00:00:00.000Z' },
      ];
    });

    it('OPERATOR gets them newest first, paged', async () => {
      const res = await get(app, `${path}?page=0&size=1`, staff('OPERATOR'));
      assert.equal(res.status, 200);
      assert.ok(failuresOk(res.json), JSON.stringify(failuresOk.errors));
      assert.equal(res.json.totalElements, 2);
      assert.equal(res.json.content[0].failureReason, 'timeout');
      assert.deepEqual([res.json.page, res.json.size], [0, 1]);
    });

    it('403 for other roles (ROLE_FORBIDDEN) and without the gateway identity', async () => {
      for (const role of ['ADMIN', 'SELLER', 'BUYER', 'ARBITRATOR']) {
        const res = await get(app, path, staff(role));
        assert.equal(res.status, 403, role);
        assert.equal(res.json.code, 'ROLE_FORBIDDEN');
      }
      const noGateway = await get(app, path, { 'X-User-Id': 'u-1', 'X-User-Role': 'OPERATOR' });
      assert.equal(noGateway.status, 403);
      assert.equal(noGateway.json.code, 'GATEWAY_IDENTITY_REQUIRED');
    });

    it('400 for a bad page or size', async () => {
      for (const q of ['size=0', 'size=101', 'page=-1', 'page=x']) {
        assert.equal((await get(app, `${path}?${q}`, staff('OPERATOR'))).status, 400, q);
      }
    });
  });
});

const MYSQL_URL = process.env.PRICING_TEST_MYSQL_URL;
(MYSQL_URL ? describe : describe.skip)('#902 queries on real MySQL (PRICING_TEST_MYSQL_URL)', () => {
  let pool: mysql.Pool;
  let repo: MysqlPriceHistoryRepository;
  const province = `p-${randomUUID().slice(0, 8)}`;

  beforeAll(async () => {
    const conn = await mysql.createConnection({ uri: MYSQL_URL!, multipleStatements: true });
    try {
      await applyMigrations(conn);
    } finally {
      await conn.end();
    }
    pool = createMysqlPool({ uri: MYSQL_URL! });
    repo = new MysqlPriceHistoryRepository(pool);
    for (const row of [
      quote({ provinceSlug: province, capturedAt: '2026-09-05', price: '80000.00' }),
      quote({ provinceSlug: province, capturedAt: '2026-10-10', price: '99000.00', ingestedAt: '2026-10-10T01:00:00.000Z' }),
      quote({ provinceSlug: province, capturedAt: '2026-10-10', price: '100500.00', ingestedAt: '2026-10-10T09:00:00.000Z' }),
    ]) {
      await repo.append({ ...row, idempotencyKey: randomUUID() });
    }
  });
  afterAll(() => pool?.end());

  it('dailyPrices keeps the latest ingested of each day, from the given date', async () => {
    assert.deepEqual(await repo.dailyPrices('COFFEE', province, 'ca-phe-robusta-nhan-xo', '2026-09-06'), [
      { date: '2026-10-10', price: '100500.00' },
    ]);
  });

  it('latestPerSeries and findLatest(onOrBefore) feed the overview', async () => {
    const mine = (await repo.latestPerSeries('COFFEE')).filter((q) => q.provinceSlug === province);
    assert.deepEqual(mine.map((q) => [q.capturedAt, q.price]), [['2026-10-10', '100500.00']]);
    const before = await repo.findLatest('COFFEE', province, 'ca-phe-robusta-nhan-xo', '2026-09-10');
    assert.equal(before?.price, '80000.00');
  });

  it('listIngestionFailures pages newest first', async () => {
    const older = `it-older ${randomUUID()}`;
    const newer = `it-newer ${randomUUID()}`;
    await repo.recordIngestionFailure('COFFEE', older);
    await new Promise((r) => setTimeout(r, 5));
    await repo.recordIngestionFailure('COFFEE', newer);
    // Other spec files write failures to the same database meanwhile, so look only at the rows of this test.
    const page = await repo.listIngestionFailures(0, 100);
    const mine = page.content.filter((f) => [older, newer].includes(f.failureReason));
    assert.deepEqual(mine.map((f) => f.failureReason), [newer, older]);
    assert.ok(page.totalElements >= 2);
    assert.match(mine[0]!.detectedAt, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/);
    assert.equal((await repo.listIngestionFailures(0, 1)).content.length, 1);
  });
});
