import type { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { APP_FILTER } from '@nestjs/core';
import { Test } from '@nestjs/testing';
import { DeadLetterError } from '@agricontract/eventing';
import request from 'supertest';
import type { App } from 'supertest/types';
import { DeadLetterIntake } from '../messaging/dead-letter.intake';
import { DeadLettersController } from './dead-letters.controller';
import { ErrorEnvelopeFilter } from './error-envelope.filter';

const SECRET = 'gateway-test';
const ACTOR = '0f8fad5b-d9cb-469f-a165-70867728950e';
const ID = '7c9e6679-7425-40de-944b-e07fc1f90ae7';
const KEY = '5e4d3c2b-1a0f-4e9d-8c7b-6a5f4e3d2c1b';
const PATH = '/api/v1/admin/dlq/conversation/messages';
const reason = 'The cause is fixed';

/** Routes, roles and error envelope; the rules are tested in @agricontract/eventing. */
describe('/api/v1/admin/dlq/conversation/messages', () => {
  let app: INestApplication;
  const letters = {
    page: jest.fn(),
    replay: jest.fn(),
    decide: jest.fn(),
    park: jest.fn(),
  };
  const as = (role: string) => ({
    'X-Gateway-Secret': SECRET,
    'X-User-Id': ACTOR,
    'X-User-Role': role,
    'Idempotency-Key': KEY,
  });
  const post = (action: string, role: string, body: object) =>
    request(app.getHttpServer() as App)
      .post(`${PATH}/${ID}/${action}`)
      .set(as(role))
      .send(body);

  beforeEach(async () => {
    jest.resetAllMocks();
    const moduleRef = await Test.createTestingModule({
      controllers: [DeadLettersController],
      providers: [
        { provide: DeadLetterIntake, useValue: { letters } },
        { provide: ConfigService, useValue: { get: () => SECRET } },
        { provide: APP_FILTER, useClass: ErrorEnvelopeFilter },
      ],
    }).compile();
    app = moduleRef.createNestApplication({ logger: false });
    await app.init();
  });
  afterEach(() => app.close());

  it('lists for OPERATOR and ADMIN', async () => {
    letters.page.mockResolvedValue({ content: [] });

    for (const role of ['OPERATOR', 'ADMIN']) {
      await request(app.getHttpServer() as App)
        .get(`${PATH}?status=OPEN&page=1&size=5`)
        .set(as(role))
        .expect(200, { content: [] });
    }

    expect(letters.page).toHaveBeenCalledWith(
      { status: 'OPEN', queue: null },
      1,
      5,
    );
  });

  it('replays and parks for OPERATOR, decides for ADMIN, each with 200', async () => {
    const command = (actorRole: string) => ({
      deadLetterId: ID,
      actorId: ACTOR,
      actorRole,
      idempotencyKey: KEY,
      reason,
    });
    letters.replay.mockResolvedValue({ status: 'PROPOSED' });
    letters.park.mockResolvedValue({ status: 'PARKED' });
    letters.decide.mockResolvedValue({ status: 'REPLAYED' });

    await post('replay', 'OPERATOR', { reason }).expect(200, {
      status: 'PROPOSED',
    });
    await post('park', 'OPERATOR', { reason }).expect(200, {
      status: 'PARKED',
    });
    await post('decision', 'ADMIN', { approve: false, reason }).expect(200, {
      status: 'REPLAYED',
    });

    expect(letters.replay).toHaveBeenCalledWith(command('OPERATOR'));
    expect(letters.park).toHaveBeenCalledWith(command('OPERATOR'));
    expect(letters.decide).toHaveBeenCalledWith(command('ADMIN'), false);
  });

  it('answers every refusal with the error envelope', async () => {
    letters.decide.mockRejectedValue(
      new DeadLetterError(409, 'SAME_ACTOR', 'Not your own proposal'),
    );
    const server = app.getHttpServer() as App;

    const cases = [
      [await request(server).get(PATH), 401, 'UNAUTHORIZED'],
      [await post('replay', 'ADMIN', { reason }), 403, 'ROLE_FORBIDDEN'],
      [await post('decision', 'OPERATOR', { reason }), 403, 'ROLE_FORBIDDEN'],
      [await post('park', 'OPERATOR', {}), 400, 'VALIDATION_ERROR'],
      [
        await request(server)
          .post(`${PATH}/${ID}/park`)
          .set({ ...as('OPERATOR'), 'Content-Type': 'application/json' })
          .send('{"reason":'),
        400,
        'VALIDATION_ERROR',
      ],
      [
        await post('decision', 'ADMIN', { approve: true, reason }),
        409,
        'SAME_ACTOR',
      ],
    ] as const;

    for (const [res, status, code] of cases) {
      expect(res.status).toBe(status);
      expect(res.body).toMatchObject({ status, code });
      expect(res.body).toHaveProperty('traceId');
    }
    expect(letters.replay).not.toHaveBeenCalled();
    expect(letters.park).not.toHaveBeenCalled();
  });
});
