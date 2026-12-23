import { once } from 'node:events';
import type { AddressInfo } from 'node:net';
import type { Server } from 'node:http';
import type { INestApplication } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import WebSocket from 'ws';
import { APP_OPTIONS } from '../../app.options';
import type { InAppPush } from '../../application/in-app';
import { validate } from '../../config/env.validation';
import { IN_APP_PUSH_BROKER, InMemoryInAppPushBroker } from './in-app-push';
import {
  NotificationSocketServer,
  SOCKET_PATH,
} from './notification-socket.server';

const GATEWAY = 'gateway-test';
const ALICE = 'user-alice';
const BOB = 'user-bob';

const push = (notificationId: string): InAppPush => ({
  kind: 'NOTIFICATION',
  notificationId,
  type: 'CONTRACT_ACTIVATED',
  contractId: null,
  milestoneId: null,
  createdAt: '2026-12-11T03:00:00.000Z',
  unreadCount: 1,
});

/** The handshake outcome: the open socket, the HTTP status it was refused with, or 'destroyed'. */
const connect = (
  url: string,
  headers: Record<string, string>,
): Promise<WebSocket | number | 'destroyed'> =>
  new Promise((resolve) => {
    const ws = new WebSocket(url, { headers });
    ws.once('open', () => resolve(ws));
    ws.once('unexpected-response', (_req, res) => {
      resolve(res.statusCode ?? 0);
      res.resume();
    });
    ws.once('error', () => resolve('destroyed'));
  });

describe('NotificationSocketServer (D147, §11.5)', () => {
  let app: INestApplication;
  let broker: InMemoryInAppPushBroker;
  let base: string;
  const open: WebSocket[] = [];

  beforeEach(async () => {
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
      providers: [
        { provide: IN_APP_PUSH_BROKER, useClass: InMemoryInAppPushBroker },
        NotificationSocketServer,
      ],
    }).compile();
    app = moduleRef.createNestApplication(APP_OPTIONS);
    app.get(NotificationSocketServer).attach(app.getHttpServer() as Server);
    await app.listen(0, '127.0.0.1');
    broker = app.get(IN_APP_PUSH_BROKER);
    const { port } = (app.getHttpServer() as Server).address() as AddressInfo;
    base = `ws://127.0.0.1:${port}`;
  });

  afterEach(async () => {
    for (const ws of open.splice(0)) ws.terminate();
    await app.close();
  });

  const as = async (userId: string): Promise<WebSocket> => {
    const ws = await connect(`${base}${SOCKET_PATH}`, {
      'X-Gateway-Secret': GATEWAY,
      'X-User-Id': userId,
    });
    if (!(ws instanceof WebSocket)) throw new Error(`refused: ${ws}`);
    open.push(ws);
    return ws;
  };

  it.each([
    ['no gateway secret', { 'X-User-Id': ALICE }],
    [
      'a wrong gateway secret',
      { 'X-Gateway-Secret': 'nope', 'X-User-Id': ALICE },
    ],
    ['no user', { 'X-Gateway-Secret': GATEWAY }],
  ])('answers 401 and opens no socket with %s', async (_c, headers) => {
    await expect(connect(`${base}${SOCKET_PATH}`, headers)).resolves.toBe(401);
  });

  it('destroys an upgrade on any other path', async () => {
    await expect(
      connect(`${base}/ws/v1/conversations`, {
        'X-Gateway-Secret': GATEWAY,
        'X-User-Id': ALICE,
      }),
    ).resolves.toBe('destroyed');
  });

  it("delivers a user's push to that user's socket only", async () => {
    const alice = await as(ALICE);
    const bob = await as(BOB);
    const got = { alice: [] as unknown[], bob: [] as unknown[] };
    alice.on('message', (d: Buffer) =>
      got.alice.push(JSON.parse(d.toString())),
    );
    bob.on('message', (d: Buffer) => got.bob.push(JSON.parse(d.toString())));
    const forAlice = push('6c5d4e3f-2a1b-4c0d-9e8f-7a6b5c4d3e2f');
    const forBob = push('7d6e5f4a-3b2c-4d1e-8f9a-0b1c2d3e4f5a');

    const aliceGets = once(alice, 'message');
    broker.push(ALICE, forAlice);
    await aliceGets;
    const bobGets = once(bob, 'message');
    broker.push(BOB, forBob);
    await bobGets;
    // A marker push to Alice after Bob's: once it arrives, a stray copy of Bob's would have too.
    const marker = once(alice, 'message');
    broker.push(ALICE, { kind: 'UNREAD_COUNT', unreadCount: 0 });
    await marker;

    expect(got.alice).toEqual([
      forAlice,
      { kind: 'UNREAD_COUNT', unreadCount: 0 },
    ]);
    expect(got.bob).toEqual([forBob]);
  });

  it('closes the socket with 1008 when the client sends a frame', async () => {
    const alice = await as(ALICE);
    const closed = once(alice, 'close');
    alice.send('hello');
    const [code] = (await closed) as [number];
    expect(code).toBe(1008);
  });
});
