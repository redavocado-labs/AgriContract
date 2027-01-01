import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { currentCorrelationId } from '@agricontract/eventing';
import WebSocket from 'ws';
import {
  FakeListingOwners,
  FakeMemberships,
  FakeRfqSummaries,
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../../test/support/fakes';
import {
  BUYER_ORG,
  BUYER_USER,
  OTHER_ORG,
  OTHER_USER,
  SELLER_ORG,
  SELLER_USER,
  membership,
} from '../../../test/support/fixtures';
import { ConversationUseCases } from '../../application/conversation.use-cases';
import {
  ConversationSocketServer,
  SOCKET_PATH,
} from './conversation-socket.server';
import { InMemoryPushBroker } from './push-broker';

const SECRET = 'gateway-secret';

describe('ConversationSocketServer (push only, design §3)', () => {
  let http: Server;
  let sockets: ConversationSocketServer;
  let broker: InMemoryPushBroker;
  let members: FakeMemberships;
  let url: string;
  const open: WebSocket[] = [];

  beforeEach(async () => {
    broker = new InMemoryPushBroker();
    members = new FakeMemberships();
    members.add(membership(BUYER_USER, BUYER_ORG));
    members.add(membership(SELLER_USER, SELLER_ORG));
    members.add(membership(OTHER_USER, OTHER_ORG));
    sockets = new ConversationSocketServer(
      broker,
      new ConversationUseCases(
        new InMemoryConversationStore(),
        members,
        new FakeRfqSummaries(),
        new FakeListingOwners(),
        broker,
        new FixedClock(),
        new SequentialIds(),
      ),
      SECRET,
    );
    http = createServer((_req, res) => res.end());
    sockets.attach(http);
    await new Promise<void>((resolve) => http.listen(0, '127.0.0.1', resolve));
    url = `ws://127.0.0.1:${(http.address() as AddressInfo).port}${SOCKET_PATH}`;
  });

  afterEach(async () => {
    for (const ws of open) ws.terminate();
    open.length = 0;
    sockets.close();
    await new Promise((resolve) => http.close(resolve));
  });

  const connect = (headers: Record<string, string>, path = url) =>
    new Promise<WebSocket>((resolve, reject) => {
      const ws = new WebSocket(path, { headers });
      open.push(ws);
      ws.once('open', () => resolve(ws));
      ws.once('unexpected-response', (_req, res) =>
        reject(new Error(`HTTP ${res.statusCode}`)),
      );
      ws.once('error', reject);
    });
  const as = (userId: string, roles = 'BUYER') => ({
    'X-Gateway-Secret': SECRET,
    'X-User-Id': userId,
    'X-User-Role': roles,
  });
  const next = (ws: WebSocket) =>
    new Promise<unknown>((resolve) =>
      ws.once('message', (data: Buffer) =>
        resolve(JSON.parse(data.toString())),
      ),
    );

  it('pushes {conversationId, messageId, sequence} to the organizations in the audience only', async () => {
    const buyer = await connect(as(BUYER_USER));
    const other = await connect(as(OTHER_USER));
    const received: unknown[] = [];
    other.on('message', (d: Buffer) => received.push(d.toString()));

    const got = next(buyer);
    broker.publish({
      conversationId: 'c-1',
      messageId: 'm-1',
      sequence: 4,
      audience: [BUYER_ORG, SELLER_ORG],
    });

    expect(await got).toEqual({
      conversationId: 'c-1',
      messageId: 'm-1',
      sequence: 4,
    });
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(received).toEqual([]);
  });

  it('checks the membership under the correlationId of the handshake (D185)', async () => {
    const id = '5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10';
    const ids: Array<string | undefined> = [];
    jest.spyOn(members, 'find').mockImplementation((userId) => {
      ids.push(currentCorrelationId());
      return Promise.resolve(members.members.get(userId) ?? null);
    });

    await connect({ ...as(BUYER_USER), 'X-Correlation-Id': id });

    expect(ids).toEqual([id]);
  });

  it.each([
    ['no gateway identity', {}, 'HTTP 401'],
    ['a staff role', as(BUYER_USER, 'OPERATOR'), 'HTTP 403'],
    [
      'someone with no organization',
      as('eeeeeeee-0000-4000-8000-000000000001'),
      'HTTP 403',
    ],
  ])('refuses the handshake with %s', async (_case, headers, error) => {
    await expect(connect(headers)).rejects.toThrow(error);
    expect(broker.subscribers).toBe(0);
  });

  it('answers 503 when user-service does not answer', async () => {
    members.unavailable = true;

    await expect(connect(as(BUYER_USER))).rejects.toThrow('HTTP 503');
  });

  it('closes a socket the client writes to, and forgets it', async () => {
    const ws = await connect(as(BUYER_USER));
    const closed = new Promise<number>((resolve) => ws.once('close', resolve));

    ws.send('{"text":"gửi qua socket"}');

    expect(await closed).toBe(1008);
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(broker.subscribers).toBe(0);
  });

  it('ignores upgrades on another path', async () => {
    await expect(
      connect(as(BUYER_USER), url.replace(SOCKET_PATH, '/ws/other')),
    ).rejects.toThrow();
  });
});
