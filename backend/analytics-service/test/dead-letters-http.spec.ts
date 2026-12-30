/** Routes, roles and error envelope of /api/v1/admin/dlq/analytics; the rules are tested in @agricontract/eventing. */
import 'reflect-metadata';
import assert from 'node:assert/strict';
import type { AddressInfo } from 'node:net';
import { Module, type INestApplication } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import { DeadLettersController } from '../src/infrastructure/http/deadLetters.controller';
import { CONFIG, DEAD_LETTERS, LOGGER } from '../src/infrastructure/nest/tokens';
import { deepEqual } from './deepEqual';

const SECRET = 'test-gateway-secret';
const ID = '7c9e6679-7425-40de-944b-e07fc1f90ae7';
const reason = 'The cause is fixed';
const calls: unknown[][] = [];
let ready = true;
const letters = {
  page: async (...args: unknown[]) => (calls.push(['page', ...args]), { content: [] }),
  replay: async ({ actorRole }: { actorRole: string }) => (calls.push(['replay', actorRole]), { status: 'REPLAYED' }),
  decide: async ({ actorRole }: { actorRole: string }, approve: boolean) => (
    calls.push(['decide', actorRole, approve]), { status: 'OPEN' }
  ),
  park: async ({ actorRole }: { actorRole: string }) => (calls.push(['park', actorRole]), { status: 'PARKED' }),
};

@Module({
  controllers: [DeadLettersController],
  providers: [
    { provide: DEAD_LETTERS, useValue: () => (ready ? letters : undefined) },
    { provide: CONFIG, useValue: { gatewaySecret: SECRET } },
    { provide: LOGGER, useValue: { info() {}, warn() {}, error() {}, debug() {} } },
  ],
})
class DeadLettersTestModule {}

describe('/api/v1/admin/dlq/analytics/messages (Nest)', () => {
  let app: INestApplication;
  let base = '';

  beforeAll(async () => {
    app = await NestFactory.create(DeadLettersTestModule, { logger: false, bodyParser: false }); // as main.ts
    await app.listen(0, '127.0.0.1');
    base = `http://127.0.0.1:${(app.getHttpServer() as { address(): AddressInfo }).address().port}/api/v1/admin/dlq/analytics/messages`;
  });
  afterAll(async () => {
    await app.close();
  });
  beforeEach(() => {
    calls.length = 0;
    ready = true;
  });

  const send = async (path: string, role: string, body?: string) => {
    const res = await fetch(base + path, {
      method: body === undefined ? 'GET' : 'POST',
      headers: {
        'X-Gateway-Secret': SECRET,
        'X-User-Id': ID,
        'X-User-Role': role,
        'Idempotency-Key': ID,
        'Content-Type': 'application/json',
      },
      ...(body === undefined ? {} : { body }),
    });
    return { status: res.status, body: (await res.json()) as Record<string, unknown> };
  };

  it('routes the four operations', async () => {
    deepEqual(await send('?status=OPEN', 'ADMIN'), { status: 200, body: { content: [] } });
    deepEqual(await send(`/${ID}/replay`, 'OPERATOR', JSON.stringify({ reason })), { status: 200, body: { status: 'REPLAYED' } });
    deepEqual(await send(`/${ID}/decision`, 'ADMIN', JSON.stringify({ approve: false, reason })), { status: 200, body: { status: 'OPEN' } });
    deepEqual(await send(`/${ID}/park`, 'OPERATOR', JSON.stringify({ reason })), { status: 200, body: { status: 'PARKED' } });
    deepEqual(calls, [
      ['page', { status: 'OPEN', queue: null }, 0, 20],
      ['replay', 'OPERATOR'],
      ['decide', 'ADMIN', false],
      ['park', 'OPERATOR'],
    ]);
  });

  it('answers every refusal with the error envelope, 503 while starting', async () => {
    const refusal = async (path: string, role: string, body?: string) => {
      const res = await send(path, role, body);
      assert.equal(res.body.status, res.status);
      assert.ok(res.body.traceId);
      return [res.status, res.body.code];
    };
    deepEqual(await refusal(`/${ID}/replay`, 'ADMIN', JSON.stringify({ reason })), [403, 'ROLE_FORBIDDEN']);
    deepEqual(await refusal(`/${ID}/park`, 'OPERATOR', '{"reason":'), [400, 'VALIDATION_ERROR']);
    ready = false;
    deepEqual(await refusal('', 'ADMIN'), [503, 'SERVICE_UNAVAILABLE']);
    deepEqual(calls, []);
  });
});
