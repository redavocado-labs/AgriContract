/**
 * The three UC53 endpoints through a real Nest application with a fake ReportReader: ADMIN only (no
 * fallback), 400 VALIDATION_ERROR on a bad year or month, 503 while starting, and every 200 body valid
 * against the frozen response schema in supplementary-services-api.yaml (AJV is the oracle).
 */
import 'reflect-metadata';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import type { AddressInfo } from 'node:net';
import { join, resolve } from 'node:path';
import { Module, type INestApplication } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import Ajv2020Module from 'ajv/dist/2020.js';
import yaml from 'js-yaml';
import { ReportsUnavailable } from '../src/application/errors';
import type { ReportReader } from '../src/application/port';
import { ReportsController } from '../src/infrastructure/http/reports.controller';
import { CONFIG, LOGGER, REPORT_READER } from '../src/infrastructure/nest/tokens';

const SECRET = 'test-gateway-secret';
const silent = { info() {}, warn() {}, error() {}, debug() {} };

const api = yaml.load(
  readFileSync(join(resolve(__dirname, '../../..'), 'contracts/events/supplementary-services-api.yaml'), 'utf8'),
) as { components: { schemas: Record<string, object> } };
const Ajv2020 = ((Ajv2020Module as unknown as { default?: unknown }).default ?? Ajv2020Module) as new (opts: object) => {
  addSchema(schema: object, key: string): void;
  getSchema(ref: string): ((data: unknown) => boolean) & { errors?: unknown };
};
const ajv = new Ajv2020({ allErrors: true, strict: false });
ajv.addSchema({ components: api.components }, 'api');
const schema = (name: string) => ajv.getSchema(`api#/components/schemas/${name}`);

let unavailable = false;
const reader: ReportReader = {
  async settledByCommodity() {
    if (unavailable) throw new ReportsUnavailable();
    return [{ commodity: 'COFFEE', settled: 120 }];
  },
  async terminationCounts() {
    return [
      { commodity: 'COFFEE', terminationType: 'TERMINATION_FOR_BREACH', finalBreachingRole: 'SELLER', count: 9 },
      { commodity: null, terminationType: 'WITHDRAW_OFFER', finalBreachingRole: null, count: 2 },
    ];
  },
  async milestoneTotals() {
    return { milestoneCount: 2, locked: '100.00', actual: '97.00', shortfall: '3.00', forceMajeureShortfall: '0.00' };
  },
  async forceMajeureCounts() {
    return [{ commodity: 'COFFEE', month: '2026-09', incidents: 2 }];
  },
};

@Module({
  controllers: [ReportsController],
  providers: [
    { provide: REPORT_READER, useValue: reader },
    { provide: CONFIG, useValue: { gatewaySecret: SECRET } },
    { provide: LOGGER, useValue: silent },
  ],
})
class ReportsTestModule {}

const admin = { 'X-Gateway-Secret': SECRET, 'X-User-Id': 'u-1', 'X-User-Role': 'ADMIN' };

describe('GET /api/v1/analytics/* (Nest)', () => {
  let app: INestApplication;
  let base = '';

  beforeAll(async () => {
    app = await NestFactory.create(ReportsTestModule, { logger: false });
    await app.listen(0, '127.0.0.1');
    base = `http://127.0.0.1:${(app.getHttpServer() as { address(): AddressInfo }).address().port}/api/v1/analytics`;
  });
  afterAll(async () => {
    await app.close();
  });
  afterEach(() => {
    unavailable = false;
  });

  const get = (path: string, headers: Record<string, string> = admin) => fetch(`${base}${path}`, { headers });

  it.each([
    ['/terminations?year=2026', 'TerminationReport'],
    ['/escrow-effectiveness?month=2026-10', 'EscrowEffectivenessReport'],
    ['/force-majeure-trends?year=2026', 'ForceMajeureTrendReport'],
  ])('%s answers 200 with a body valid against %s', async (path, name) => {
    const res = await get(path);
    assert.equal(res.status, 200);
    const body = await res.json();
    const validate = schema(name);
    assert.ok(validate(body), JSON.stringify(validate.errors));
  });

  it('terminations keep withdrawn offers apart', async () => {
    const body = (await (await get('/terminations?year=2026')).json()) as { withdrawnOffers: number; data: Array<{ sellerBreachRate: number }> };
    assert.equal(body.withdrawnOffers, 2);
    assert.equal(body.data[0]!.sellerBreachRate, 0.0698); // 9 / 129
  });

  it.each([
    ['no gateway secret', { 'X-User-Id': 'u-1', 'X-User-Role': 'ADMIN' }, 'GATEWAY_IDENTITY_REQUIRED'],
    ['wrong gateway secret', { ...admin, 'X-Gateway-Secret': 'nope' }, 'GATEWAY_IDENTITY_REQUIRED'],
    ['no user', { 'X-Gateway-Secret': SECRET, 'X-User-Role': 'ADMIN' }, 'GATEWAY_IDENTITY_REQUIRED'],
    ['OPERATOR (no fallback)', { ...admin, 'X-User-Role': 'OPERATOR' }, 'FORBIDDEN'],
    ['ARBITRATOR (no fallback)', { ...admin, 'X-User-Role': 'ARBITRATOR,BUYER' }, 'FORBIDDEN'],
  ])('403 for %s', async (_label, headers, code) => {
    for (const path of ['/terminations?year=2026', '/escrow-effectiveness?month=2026-10', '/force-majeure-trends?year=2026']) {
      const res = await get(path, headers as Record<string, string>);
      assert.equal(res.status, 403, path);
      assert.equal(((await res.json()) as { code: string }).code, code);
    }
  });

  it('403 comes before the query check', async () => {
    const res = await get('/terminations?year=abc', { ...admin, 'X-User-Role': 'OPERATOR' });
    assert.equal(res.status, 403);
  });

  it.each(['/terminations', '/terminations?year=1999', '/force-majeure-trends?year=20x6', '/escrow-effectiveness?month=2026-13', '/escrow-effectiveness'])(
    '400 VALIDATION_ERROR for %s',
    async (path) => {
      const res = await get(path);
      assert.equal(res.status, 400);
      const body = (await res.json()) as { code: string; path: string; traceId: string };
      assert.equal(body.code, 'VALIDATION_ERROR');
      assert.ok(body.traceId);
    },
  );

  it("answers with the gateway's X-Correlation-Id as traceId, or a new UUID when it is not a UUID", async () => {
    const failed = (id: string) => get('/terminations', { ...admin, 'X-Correlation-Id': id });
    const id = '5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10';
    const res = await failed(id);
    assert.equal(((await res.json()) as { traceId: string }).traceId, id);
    assert.equal(res.headers.get('x-trace-id'), id);
    assert.match(((await (await failed('trace-123')).json()) as { traceId: string }).traceId, /^[0-9a-f-]{36}$/);
  });

  it('503 while the database is not reachable yet', async () => {
    unavailable = true;
    const res = await get('/terminations?year=2026');
    assert.equal(res.status, 503);
    assert.equal(((await res.json()) as { code: string }).code, 'SERVICE_UNAVAILABLE');
  });
});
