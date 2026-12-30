/**
 * The dead letter store of @agricontract/eventing on real MySQL with V4
 * applied (npm run test:int, as CI runs it), with notification-service's
 * approval list. Only RabbitMQ is replaced: `sent` holds what would go out.
 */
import { randomUUID } from 'node:crypto';
import {
  DeadLetters,
  MysqlDeadLetterStore,
  MysqlTransactionRunner,
  type MysqlConnectionLike,
  type StoredDeadLetter,
} from '@agricontract/eventing';
import { createPool, type Pool, type RowDataPacket } from 'mysql2/promise';
import { validate } from '../../config/env.validation';
import { APPROVAL_QUEUES } from './dead-letter.intake';

const db = validate({
  GATEWAY_INTERNAL_SECRET: 'it',
  SERVICE_INTERNAL_SECRET: 'it',
  ...process.env,
}).db;
const MONEY = 'notification-svc.notification.contract_anchor_requested';
const REASON = 'Đã sửa nguyên nhân lỗi';
const FAILED_AT = new Date('2026-12-30T01:02:03.456Z');

describe('dead letters on real MySQL (V4)', () => {
  let pool: Pool;
  let sent: StoredDeadLetter[];
  let brokerDown: boolean;
  let letters: DeadLetters<MysqlConnectionLike>;
  let queue: string;
  let operator: string;
  let admin: string;

  const newPool = (dateStrings = false) =>
    createPool({
      host: db.host,
      port: db.port,
      database: db.name,
      user: db.username,
      password: db.password,
      timezone: 'Z',
      connectionLimit: 6,
      dateStrings,
    });
  const lettersOn = (on: Pool) =>
    new DeadLetters<MysqlConnectionLike>({
      store: new MysqlDeadLetterStore(),
      transactions: new MysqlTransactionRunner(on),
      approvalQueues: APPROVAL_QUEUES,
      logger: { debug() {}, info() {}, warn() {}, error() {} },
      send: async (letter) => {
        await new Promise((resolve) => setTimeout(resolve, 20));
        if (brokerDown) throw new Error('no confirm');
        sent.push(letter);
      },
    });

  beforeAll(() => {
    pool = newPool();
    letters = lettersOn(pool);
  });
  afterAll(() => pool.end());
  beforeEach(() => {
    sent = [];
    brokerDown = false;
    queue = `notification-svc.it.${randomUUID()}`;
    operator = randomUUID();
    admin = randomUUID();
  });

  const message = (over: object = {}) => ({
    queue,
    originalRoutingKey: 'notification.x',
    eventId: randomUUID() as string | null,
    eventType: 'notification.x',
    correlationId: 'corr-1',
    occurredAt: '2026-12-30T00:00:00Z',
    // Not valid UTF-8: the body must survive as bytes.
    body: Buffer.from([0x7b, 0xff, 0x00, 0x27, 0x5c, 0x7d]),
    properties: { messageId: 'm-1', headers: { a: 'b' } } as Record<
      string,
      unknown
    >,
    failedAt: FAILED_AT,
    ...over,
  });
  const only = async (status: 'OPEN' | null = null, of = letters) => {
    const { content } = await of.page({ status, queue }, 0, 20);
    expect(content).toHaveLength(1);
    return content[0];
  };
  const by = (
    actorId: string,
    deadLetterId: string,
    key: string = randomUUID(),
  ) => ({
    deadLetterId,
    actorId,
    actorRole: actorId === admin ? 'ADMIN' : 'OPERATOR',
    idempotencyKey: key,
    reason: REASON,
  });
  const trail = async (
    deadLetterId: string,
  ): Promise<Array<Record<string, unknown>>> => {
    const [rows] = await pool.query<RowDataPacket[]>(
      'SELECT action, actor_id, actor_role, event_id, reason FROM dead_letter_action WHERE dead_letter_id = ? ORDER BY id',
      [deadLetterId],
    );
    return rows.map((r) => ({ ...r }));
  };

  it('replays the stored bytes, and the same event failing again reopens its row', async () => {
    const dead = message();
    await letters.record(dead);
    const open = await only('OPEN');
    expect(open).toMatchObject({
      queue,
      eventId: dead.eventId,
      approvalRequired: false,
      failureCount: 1,
      firstFailedAt: FAILED_AT.toISOString(),
      lastReason: null,
    });

    const replayed = await letters.replay(by(operator, open.deadLetterId));
    expect(replayed).toMatchObject({ status: 'REPLAYED', lastReason: REASON });
    expect(sent[0].body.equals(dead.body)).toBe(true);
    expect(sent[0].properties).toEqual(dead.properties);

    const later = new Date(FAILED_AT.getTime() + 60_000);
    await letters.record({ ...dead, failedAt: later });
    expect(await only()).toMatchObject({
      deadLetterId: open.deadLetterId,
      status: 'OPEN',
      failureCount: 2,
      firstFailedAt: FAILED_AT.toISOString(),
      lastFailedAt: later.toISOString(),
      lastReason: REASON,
    });
    const event_id = dead.eventId;
    expect(await trail(open.deadLetterId)).toEqual([
      {
        action: 'REPLAYED',
        actor_id: operator,
        actor_role: 'OPERATOR',
        event_id,
        reason: REASON,
      },
      {
        action: 'FAILED_AGAIN',
        actor_id: null,
        actor_role: null,
        event_id,
        reason: null,
      },
    ]);
  });

  it('a contract anchor needs an ADMIN; a locked proposer loses the proposal', async () => {
    queue = MONEY;
    const { eventId, ...rest } = message();
    await letters.record({ eventId, ...rest });
    const find = async () =>
      (await letters.page({ status: null, queue }, 0, 100)).content.find(
        (l) => l.eventId === eventId,
      )!;
    const { deadLetterId } = await find();

    await letters.replay(by(operator, deadLetterId));
    const proposed = await find();
    expect(proposed).toMatchObject({
      status: 'PROPOSED',
      approvalRequired: true,
      proposedBy: operator,
    });
    expect(Date.now() - Date.parse(proposed.proposedAt!)).toBeLessThan(60_000);
    await expect(
      letters.decide(by(operator, deadLetterId), true),
    ).rejects.toMatchObject({ code: 'SAME_ACTOR' });

    await letters.cancelProposalsOf(operator, randomUUID());
    await letters.cancelProposalsOf(operator, randomUUID());
    expect(await find()).toMatchObject({
      status: 'OPEN',
      proposedBy: null,
      proposedAt: null,
    });

    await letters.replay(by(operator, deadLetterId));
    brokerDown = true;
    await expect(
      letters.decide(by(admin, deadLetterId), true),
    ).rejects.toMatchObject({ status: 503 });
    expect(await find()).toMatchObject({ status: 'PROPOSED' });
    brokerDown = false;
    await letters.decide(by(admin, deadLetterId), true);

    expect(sent).toHaveLength(1);
    expect((await trail(deadLetterId)).map((a) => a.action)).toEqual([
      'PROPOSED',
      'CANCELLED',
      'PROPOSED',
      'APPROVED',
    ]);
  });

  it('two replays at once send once; the same key twice at once gives one answer', async () => {
    await letters.record(message());
    const { deadLetterId } = await only();
    const two = await Promise.allSettled([
      letters.replay(by(operator, deadLetterId)),
      letters.replay(by(operator, deadLetterId)),
    ]);
    expect(two.map((r) => r.status).sort()).toEqual(['fulfilled', 'rejected']);
    expect(sent).toHaveLength(1);

    queue = `notification-svc.it.${randomUUID()}`;
    await letters.record(message());
    const again = by(operator, (await only()).deadLetterId);
    const [first, second] = await Promise.all([
      letters.replay(again),
      letters.replay(again),
    ]);
    expect(second).toEqual(first);
    expect(first).toMatchObject({ status: 'REPLAYED', lastReason: REASON });
    expect(sent).toHaveLength(2);
  });

  it('many letters replayed at once do not block each other', async () => {
    for (let i = 0; i < 20; i += 1) await letters.record(message());
    const { content } = await letters.page({ status: 'OPEN', queue }, 0, 100);

    await Promise.all(
      content.map((l) => letters.replay(by(operator, l.deadLetterId))),
    );

    expect(sent).toHaveLength(20);
  });

  it('messages without an eventId each keep their own row and can only be parked', async () => {
    const before = await letters.countWaiting();
    await letters.record(message({ eventId: null, eventType: null }));
    await letters.record(message({ eventId: null, eventType: null }));
    const { content, totalElements, totalPages } = await letters.page(
      { status: null, queue },
      1,
      1,
    );
    expect([content.length, totalElements, totalPages]).toEqual([1, 2, 2]);
    expect(await letters.countWaiting()).toBe(before + 2);

    const { deadLetterId } = content[0];
    await expect(
      letters.replay(by(operator, deadLetterId)),
    ).rejects.toMatchObject({ code: 'DEAD_LETTER_STATE_CONFLICT' });
    await letters.park(by(operator, deadLetterId));
    expect(await letters.countWaiting()).toBe(before + 1);
  });

  it('reads the same times from a pool with dateStrings (analytics-service)', async () => {
    await letters.record(message());
    const strings = newPool(true);
    try {
      expect(await only(null, lettersOn(strings))).toEqual(await only());
    } finally {
      await strings.end();
    }
  });
});
