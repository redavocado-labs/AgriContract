import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { INestApplication } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { load } from 'js-yaml';
import request from 'supertest';
import type { App } from 'supertest/types';
import {
  InMemoryInAppNotifications,
  InMemoryPreferences,
  RecordingPush,
} from '../../../test/support/fakes';
import { APP_OPTIONS } from '../../app.options';
import { MyNotificationsUseCases } from '../../application/my-notifications.use-cases';
import { validate } from '../../config/env.validation';
import { MyNotificationsController } from './my-notifications.controller';

const GATEWAY = 'gateway-test';
const ME = 'user-me';
const KEY = '5e4d3c2b-1a0f-4e9d-8c7b-6a5f4e3d2c1b';
const ALL_ON = { contract: true, delivery: true, dispute: true, money: true };

const contract = load(
  readFileSync(
    join(
      __dirname,
      '../../../../../contracts/events/supplementary-services-api.yaml',
    ),
    'utf8',
  ),
) as { components: { schemas: Record<string, object> } };
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
const pageOk = ajv.compile(contract.components.schemas.NotificationPage);
const preferencesOk = ajv.compile(
  contract.components.schemas.NotificationPreferences,
);
/** The 200 body matches its schema in supplementary-services-api.yaml (#897 DoD). */
const expectSchema = (ok: typeof pageOk, body: unknown) => {
  ok(body);
  expect(ok.errors ?? []).toEqual([]);
};

describe('/api/v1/notifications (D147)', () => {
  let app: INestApplication;
  let rows: InMemoryInAppNotifications;
  let preferences: InMemoryPreferences;

  beforeEach(async () => {
    rows = new InMemoryInAppNotifications();
    preferences = new InMemoryPreferences();
    rows.insert({
      notificationId: '6c5d4e3f-2a1b-4c0d-9e8f-7a6b5c4d3e2f',
      recipientUserId: ME,
      notificationType: 'CONTRACT_ACTIVATED',
      eventId: 'e-1',
      contractId: null,
      milestoneId: null,
      createdAt: new Date('2026-12-11T03:00:00Z'),
    });
    const moduleRef = await Test.createTestingModule({
      imports: [
        ConfigModule.forRoot({
          isGlobal: true,
          ignoreEnvFile: true,
          validate: () =>
            validate({
              GATEWAY_INTERNAL_SECRET: GATEWAY,
              SERVICE_INTERNAL_SECRET: 'service-test',
            }),
        }),
      ],
      controllers: [MyNotificationsController],
      providers: [
        {
          provide: MyNotificationsUseCases,
          useFactory: () =>
            new MyNotificationsUseCases(rows, preferences, new RecordingPush()),
        },
      ],
    }).compile();
    app = moduleRef.createNestApplication(APP_OPTIONS);
    await app.init();
  });

  afterEach(() => app.close());

  const http = () => request(app.getHttpServer() as App);
  const asMe = (r: request.Test) =>
    r.set('X-Gateway-Secret', GATEWAY).set('X-User-Id', ME);

  it.each([
    ['no gateway secret', {}],
    ['a wrong gateway secret', { 'X-Gateway-Secret': 'nope', 'X-User-Id': ME }],
    ['no user', { 'X-Gateway-Secret': GATEWAY }],
  ])('answers 401 UNAUTHORIZED with %s', async (_c, headers) => {
    for (const req of [
      () => http().get('/api/v1/notifications/mine'),
      () => http().post('/api/v1/notifications/mine/read').send({}),
      () => http().get('/api/v1/notifications/preferences'),
      () =>
        http().put('/api/v1/notifications/preferences').send({ email: ALL_ON }),
    ]) {
      const res = await req().set(headers);
      expect(res.status).toBe(401);
      expect((res.body as { code: string }).code).toBe('UNAUTHORIZED');
    }
  });

  it('lists, marks read (204) and lists again', async () => {
    const first = await asMe(http().get('/api/v1/notifications/mine')).expect(
      200,
    );
    expect(first.body).toMatchObject({ unreadCount: 1, totalElements: 1 });
    expectSchema(pageOk, first.body);

    await asMe(http().post('/api/v1/notifications/mine/read'))
      .send({})
      .expect(204);
    const after = await asMe(
      http().get('/api/v1/notifications/mine?unread=true'),
    ).expect(200);
    expect(after.body).toMatchObject({ unreadCount: 0, content: [] });
    expectSchema(pageOk, after.body);

    const all = await asMe(http().get('/api/v1/notifications/mine')).expect(
      200,
    );
    expect(
      (all.body as { content: Array<{ readAt: unknown }> }).content[0].readAt,
    ).toEqual(expect.any(String));
    expectSchema(pageOk, all.body);
  });

  it('answers 400 VALIDATION_ERROR for a bad query or body', async () => {
    const res = await asMe(
      http().get('/api/v1/notifications/mine?size=0'),
    ).expect(400);
    expect((res.body as { code: string }).code).toBe('VALIDATION_ERROR');
    await asMe(http().put('/api/v1/notifications/preferences'))
      .send({ email: ALL_ON })
      .expect(400); // no Idempotency-Key
  });

  it('reads and replaces the email preferences', async () => {
    const email = { ...ALL_ON, money: false };
    const put = await asMe(http().put('/api/v1/notifications/preferences'))
      .set('Idempotency-Key', KEY)
      .send({ email })
      .expect(200, { email });
    expectSchema(preferencesOk, put.body);
    const get = await asMe(
      http().get('/api/v1/notifications/preferences'),
    ).expect(200, { email });
    expectSchema(preferencesOk, get.body);
  });
});
