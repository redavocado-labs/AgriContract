import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { Readable } from 'node:stream';
import { beforeEach, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import Ajv2020Module from 'ajv/dist/2020.js';
import addFormatsModule from 'ajv-formats';
import yaml from 'js-yaml';
import type { AmqpChannelLike, AmqpMessageLike } from '../src/amqp.js';
import { DeadLetterApi, type DeadLetterRequest } from '../src/dead-letter-api.js';
import {
  resendDeadLetter,
  staffAccountConsumer,
  startDeadLetterIntake,
  toDeadMessage,
} from '../src/dead-letter-amqp.js';
import {
  DeadLetterError,
  DeadLetters,
  type DeadLetterAction,
  type DeadLetterStatus,
  type DeadLetterStore,
  type DeadMessage,
  type StoredDeadLetter,
} from '../src/dead-letter.js';
import { createEnvelope } from '../src/envelope.js';
import { NonRetryableError } from '../src/errors.js';
import type { TransactionRunner } from '../src/ports.js';
import { FakeConfirmChannel, silentLogger } from './fakes.js';

const MONEY = 'svc.contract.terminated';
const PLAIN = 'svc.contract.signed';
const OPERATOR = randomUUID();
const ADMIN = randomUUID();
const REASON = 'The cause is fixed';

type State = { letters: StoredDeadLetter[]; actions: DeadLetterAction[] };

/** The semantics of MysqlDeadLetterStore (its SQL is tested on MySQL by notification-service), with rollback. */
class FakeStore implements DeadLetterStore<State>, TransactionRunner<State> {
  committed: State = { letters: [], actions: [] };

  async inTransaction<T>(work: (tx: State) => Promise<T>): Promise<T> {
    const tx = { letters: this.committed.letters.map((l) => ({ ...l })), actions: [...this.committed.actions] };
    const result = await work(tx);
    this.committed = tx;
    return result;
  }
  async record(tx: State, { failedAt, ...message }: DeadMessage) {
    const known = tx.letters.find((l) => l.eventId !== null && l.eventId === message.eventId && l.queue === message.queue);
    if (known) {
      known.failureCount += 1;
      known.lastFailedAt = failedAt.toISOString();
      if (known.status === 'REPLAYED') known.status = 'OPEN';
      return { deadLetterId: known.deadLetterId, failedAgain: true };
    }
    const at = failedAt.toISOString();
    const deadLetterId = randomUUID();
    tx.letters.push({
      ...message,
      deadLetterId,
      status: 'OPEN',
      failureCount: 1,
      firstFailedAt: at,
      lastFailedAt: at,
      proposedBy: null,
      proposedAt: null,
      lastReason: null,
    });
    return { deadLetterId, failedAgain: false };
  }
  async page(tx: State, filter: { status: DeadLetterStatus | null; queue: string | null }, page: number, size: number) {
    const all = tx.letters.filter(
      (l) => (!filter.status || l.status === filter.status) && (!filter.queue || l.queue === filter.queue),
    );
    return { content: all.slice(page * size, (page + 1) * size), totalElements: all.length };
  }
  async lock(tx: State, id: string) {
    const letter = tx.letters.find((l) => l.deadLetterId === id);
    const reasons = tx.actions.filter((a) => a.deadLetterId === id && a.reason !== null);
    return letter ? { ...letter, lastReason: reasons.at(-1)?.reason ?? null } : null;
  }
  async lockProposalsOf(tx: State, userId: string) {
    return tx.letters.filter((l) => l.status === 'PROPOSED' && l.proposedBy === userId);
  }
  async setStatus(tx: State, id: string, status: DeadLetterStatus, proposedBy: string | null) {
    const letter = tx.letters.find((l) => l.deadLetterId === id)!;
    Object.assign(letter, { status, proposedBy, proposedAt: proposedBy && new Date().toISOString() });
  }
  async addAction(tx: State, action: DeadLetterAction) {
    tx.actions.push(action);
  }
  async actionByKey(tx: State, id: string, key: string) {
    return tx.actions.find((a) => a.deadLetterId === id && a.idempotencyKey === key) ?? null;
  }
  async countWaiting(tx: State) {
    return tx.letters.filter((l) => l.status === 'OPEN' || l.status === 'PROPOSED').length;
  }
}

const envelope = (eventType = 'contract.signed') =>
  createEnvelope({ eventType, producer: 'contract-service', aggregateId: 'c-1', payload: { secret: 'personal data' } });

const delivery = (body: unknown, routingKey = 'contract.signed', headers: Record<string, unknown> = {}) =>
  ({
    content: Buffer.from(typeof body === 'string' ? body : JSON.stringify(body)),
    fields: { routingKey },
    properties: { messageId: 'm-1', contentType: 'application/json', userId: 'guest', headers },
  }) as AmqpMessageLike;

let store: FakeStore;
let sent: StoredDeadLetter[];
let brokerDown: boolean;
let letters: DeadLetters<State>;

beforeEach(() => {
  store = new FakeStore();
  sent = [];
  brokerDown = false;
  letters = new DeadLetters<State>({
    store,
    transactions: store,
    approvalQueues: [MONEY],
    logger: silentLogger,
    send: async (letter) => {
      if (brokerDown) throw new Error('channel closed');
      sent.push(letter);
    },
  });
});

/** Stores one message of the queue and returns its id. */
async function dead(queue: string, body: unknown = envelope()): Promise<string> {
  await letters.record(toDeadMessage(queue, delivery(body)));
  return store.committed.letters.at(-1)!.deadLetterId;
}
const by = (actorId: string, deadLetterId: string, idempotencyKey: string = randomUUID(), reason = REASON) => ({
  deadLetterId,
  actorId,
  actorRole: actorId === ADMIN ? 'ADMIN' : 'OPERATOR',
  idempotencyKey,
  reason,
});
const refusal = (status: number, code: string) => (err: unknown) => {
  assert.ok(err instanceof DeadLetterError, String(err));
  assert.deepEqual([err.status, err.code], [status, code]);
  return true;
};
const CONFLICT = refusal(409, 'DEAD_LETTER_STATE_CONFLICT');
const trail = () => store.committed.actions.map((a) => [a.action, a.actorId, a.eventId]);

describe('DeadLetters', () => {
  it('OPERATOR replays a plain queue at once, with the same bytes', async () => {
    const event = envelope();
    const id = await dead(PLAIN, event);

    const view = await letters.replay(by(OPERATOR, id));

    assert.equal(view.status, 'REPLAYED');
    assert.equal(view.approvalRequired, false);
    assert.equal(view.lastReason, REASON);
    assert.deepEqual(JSON.parse(sent[0]!.body.toString()), event);
    assert.deepEqual(trail(), [['REPLAYED', OPERATOR, event.eventId]]);
  });

  it('a money queue is only proposed; an ADMIN other than the proposer sends it', async () => {
    const event = envelope('contract.terminated');
    const id = await dead(MONEY, event);

    const proposed = await letters.replay(by(OPERATOR, id));
    assert.deepEqual([proposed.status, proposed.proposedBy, proposed.approvalRequired], ['PROPOSED', OPERATOR, true]);
    assert.equal(sent.length, 0);
    for (const approve of [true, false]) {
      await assert.rejects(letters.decide(by(OPERATOR, id), approve), refusal(409, 'SAME_ACTOR'));
    }

    const approved = await letters.decide(by(ADMIN, id), true);
    assert.deepEqual([approved.status, approved.proposedBy], ['REPLAYED', null]);
    assert.equal(sent.length, 1);
    assert.deepEqual(trail(), [
      ['PROPOSED', OPERATOR, event.eventId],
      ['APPROVED', ADMIN, event.eventId],
    ]);
  });

  it('a refused proposal goes back to OPEN and nothing is sent', async () => {
    const id = await dead(MONEY);
    await letters.replay(by(OPERATOR, id));
    assert.equal((await letters.decide(by(ADMIN, id), false)).status, 'OPEN');
    assert.equal(sent.length, 0);
  });

  it('a replayed message that fails again reopens the same row', async () => {
    const event = envelope();
    const id = await dead(PLAIN, event);
    await letters.replay(by(OPERATOR, id));

    assert.equal(await dead(PLAIN, event), id);

    const [row, ...others] = store.committed.letters;
    assert.equal(others.length, 0);
    assert.deepEqual([row!.status, row!.failureCount], ['OPEN', 2]);
    assert.deepEqual(trail().at(-1), ['FAILED_AGAIN', null, event.eventId]);
  });

  it('the same event in another queue is another dead letter', async () => {
    const event = envelope();
    assert.notEqual(await dead(PLAIN, event), await dead(MONEY, event));
  });

  it('parks from OPEN, keeps the message, and replays it from PARKED', async () => {
    const id = await dead(PLAIN);
    assert.equal((await letters.park(by(OPERATOR, id))).status, 'PARKED');
    await assert.rejects(letters.park(by(OPERATOR, id)), CONFLICT);
    assert.equal(await letters.countWaiting(), 0);
    assert.equal((await letters.replay(by(OPERATOR, id))).status, 'REPLAYED');
  });

  it('a message without a readable eventId can only be parked', async () => {
    const id = await dead(PLAIN, 'not json');
    await assert.rejects(letters.replay(by(OPERATOR, id)), CONFLICT);
    assert.equal((await letters.park(by(OPERATOR, id))).status, 'PARKED');
    assert.equal(sent.length, 0);
  });

  it('refuses every step from the wrong state, and an unknown id', async () => {
    const id = await dead(MONEY);
    await assert.rejects(letters.decide(by(ADMIN, id), true), CONFLICT);
    await letters.replay(by(OPERATOR, id));
    await assert.rejects(letters.replay(by(OPERATOR, id)), CONFLICT);
    await assert.rejects(letters.park(by(OPERATOR, id)), CONFLICT);
    await letters.decide(by(ADMIN, id), true);
    await assert.rejects(letters.replay(by(OPERATOR, id)), CONFLICT);
    await assert.rejects(letters.park(by(OPERATOR, randomUUID())), refusal(404, 'NOT_FOUND'));
    assert.equal(sent.length, 1);
  });

  it('503 and no change when the broker does not confirm, for a replay and for an approval', async () => {
    const plain = await dead(PLAIN);
    const money = await dead(MONEY);
    await letters.replay(by(OPERATOR, money));
    brokerDown = true;
    const before = structuredClone(store.committed.actions);

    await assert.rejects(letters.replay(by(OPERATOR, plain)), refusal(503, 'SERVICE_UNAVAILABLE'));
    await assert.rejects(letters.decide(by(ADMIN, money), true), refusal(503, 'SERVICE_UNAVAILABLE'));

    assert.deepEqual(store.committed.letters.map((l) => l.status), ['OPEN', 'PROPOSED']);
    assert.deepEqual(store.committed.actions, before);
  });

  it('the same Idempotency-Key does the work once; for another request it is a conflict', async () => {
    const id = await dead(PLAIN);
    const command = by(OPERATOR, id);
    await letters.replay(command);
    assert.equal((await letters.replay(command)).status, 'REPLAYED');
    assert.equal(sent.length, 1);
    await assert.rejects(letters.park(command), CONFLICT);
    await assert.rejects(letters.replay({ ...command, reason: 'Another reason here' }), CONFLICT);
    await assert.rejects(letters.replay({ ...command, actorId: ADMIN }), CONFLICT);
  });

  it('LOCKED cancels only that proposer, UNLOCKED restores nothing', async () => {
    const other = randomUUID();
    const mine = await dead(MONEY);
    const theirs = await dead(MONEY);
    await letters.replay(by(OPERATOR, mine));
    await letters.replay(by(other, theirs));
    const consumer = staffAccountConsumer('svc.user.staff_account_changed', letters);
    const staff = (action: string, patch: object = {}) =>
      Buffer.from(
        JSON.stringify({
          ...createEnvelope({
            eventType: 'user.staff_account_changed',
            producer: 'user-service',
            aggregateId: OPERATOR,
            payload: { userId: OPERATOR.toUpperCase(), action },
          }),
          ...patch,
        }),
      );

    await consumer.handleMessage(staff('CREATED'));
    assert.deepEqual(store.committed.letters.map((l) => l.status), ['PROPOSED', 'PROPOSED']);
    await consumer.handleMessage(staff('LOCKED'));
    await consumer.handleMessage(staff('LOCKED'));
    await consumer.handleMessage(staff('UNLOCKED'));
    assert.deepEqual(store.committed.letters.map((l) => l.status), ['OPEN', 'PROPOSED']);
    assert.equal(trail().filter(([action]) => action === 'CANCELLED').length, 1);

    for (const bad of [
      staff('DELETED'),
      staff('LOCKED', { producer: 'bank-service' }),
      staff('LOCKED', { eventType: 'user.consent_changed' }),
      staff('LOCKED', { payload: { action: 'LOCKED' } }),
    ]) {
      await assert.rejects(consumer.handleMessage(bad), NonRetryableError);
    }
  });
});

describe('toDeadMessage and resendDeadLetter', () => {
  it('keeps the first routing key and the time of death across a replay', () => {
    const event = envelope();
    const message = toDeadMessage(
      PLAIN,
      delivery(event, PLAIN, {
        'x-original-routing-key': 'contract.signed',
        'x-death': [{ time: { '!': 'timestamp', value: 1_798_600_000 } }],
      }),
    );
    assert.equal(message.originalRoutingKey, 'contract.signed');
    assert.equal(message.failedAt.getTime(), 1_798_600_000_000);
    assert.deepEqual(
      [message.eventId, message.eventType, message.occurredAt],
      [event.eventId, 'contract.signed', event.occurredAt],
    );
    assert.equal(toDeadMessage(PLAIN, delivery(event)).originalRoutingKey, 'contract.signed');
  });

  it('reads the eventId of a message off the contract, and nulls what cannot be read or stored', () => {
    const { eventId } = envelope();
    assert.equal(toDeadMessage(PLAIN, delivery({ eventId, extra: 1 })).eventId, eventId);
    for (const body of ['', 'null', '[]', '{"eventId":7}', '{"eventId":"e-1","occurredAt":"12345-01-01T00:00:00Z"}']) {
      const message = toDeadMessage(PLAIN, delivery(body));
      assert.deepEqual([message.eventId, message.occurredAt], [null, null], body);
      assert.equal(message.body.toString(), body);
    }
    assert.equal(toDeadMessage(PLAIN, delivery({ eventId, correlationId: 'x'.repeat(256) })).correlationId, null);
  });

  it('sends to the queue through the default exchange, without the death headers', async () => {
    const channel = new FakeConfirmChannel();
    const id = await dead(PLAIN);
    const letter = {
      ...store.committed.letters.find((l) => l.deadLetterId === id)!,
      properties: { messageId: 'm-1', type: 't', headers: { a: 'b', 'x-death': [], 'x-first-death-queue': 'q' } },
    };
    await assert.rejects(resendDeadLetter(channel, letter), /Unroutable/);
    channel.boundKeys.add(PLAIN);
    await resendDeadLetter(channel, letter);

    const { exchange, routingKey, options } = channel.published[1]!;
    assert.deepEqual([exchange, routingKey], ['', PLAIN]);
    assert.deepEqual(options, {
      messageId: 'm-1',
      type: 't',
      mandatory: true,
      persistent: true,
      headers: { a: 'b', 'x-original-routing-key': 'contract.signed' },
    });
    assert.equal('userId' in toDeadMessage(PLAIN, delivery(envelope())).properties, false);
  });
});

describe('startDeadLetterIntake', () => {
  class FakeChannel implements AmqpChannelLike {
    consumers = new Map<string, (msg: AmqpMessageLike | null) => void>();
    settled: string[] = [];
    cancelled: string[] = [];
    async consume(queue: string, onMessage: (msg: AmqpMessageLike | null) => void) {
      this.consumers.set(queue, onMessage);
      return { consumerTag: queue };
    }
    ack() {
      this.settled.push('ack');
    }
    nack(_msg: AmqpMessageLike, _all?: boolean, requeue?: boolean) {
      this.settled.push(requeue ? 'requeue' : 'reject');
    }
    async cancel(tag: string) {
      this.cancelled.push(tag);
    }
  }
  const settledCount = async (channel: FakeChannel, n: number) => {
    while (channel.settled.length < n) await new Promise((r) => setTimeout(r, 1));
  };

  it('acks a message only once it is stored; one that cannot be stored goes back to the DLQ', async () => {
    const channel = new FakeChannel();
    let failures = 1;
    const recorded: string[] = [];
    const intake = await startDeadLetterIntake({
      channel,
      queues: [PLAIN, MONEY],
      logger: silentLogger,
      retryDelayMs: 0,
      letters: {
        cancelProposalsOf: async () => undefined,
        record: async (message) => {
          assert.equal(channel.settled.length, recorded.length + (1 - failures));
          if (failures > 0) {
            failures -= 1;
            throw new Error('MySQL is down');
          }
          recorded.push(message.queue);
        },
      },
    });
    assert.deepEqual([...channel.consumers.keys()], [`${PLAIN}.dlq`, `${MONEY}.dlq`]);

    channel.consumers.get(`${PLAIN}.dlq`)!(delivery(envelope()));
    channel.consumers.get(`${MONEY}.dlq`)!(delivery(envelope()));
    channel.consumers.get(`${MONEY}.dlq`)!(null);
    await settledCount(channel, 2);

    assert.deepEqual(channel.settled, ['requeue', 'ack']);
    assert.deepEqual(recorded, [MONEY]);

    await intake.stop();
    channel.consumers.get(`${PLAIN}.dlq`)!(delivery(envelope()));
    await new Promise((r) => setTimeout(r, 5));
    assert.deepEqual(channel.cancelled, [`${PLAIN}.dlq`, `${MONEY}.dlq`]);
    assert.equal(channel.settled.length, 2, 'left unacked for the next instance');
  });

  it('a closed channel does not break the intake', async () => {
    const channel = new FakeChannel();
    channel.ack = () => {
      channel.settled.push('closed');
      throw new Error('Channel closed');
    };
    const intake = await startDeadLetterIntake({ channel, queues: [PLAIN], letters, logger: silentLogger });
    channel.consumers.get(`${PLAIN}.dlq`)!(delivery(envelope()));
    channel.consumers.get(`${PLAIN}.dlq`)!(delivery(envelope()));
    await settledCount(channel, 2);
    await intake.stop();
    assert.equal(store.committed.letters.length, 2);
  });
});

describe('DeadLetterApi (supplementary-services-api.yaml)', () => {
  const contract = yaml.load(
    readFileSync(
      resolve(dirname(fileURLToPath(import.meta.url)), '../../../../contracts/events/supplementary-services-api.yaml'),
      'utf8',
    ),
  ) as { components: object };
  const Ajv2020 = (Ajv2020Module as unknown as { default?: typeof Ajv2020Module }).default ?? Ajv2020Module;
  const addFormats = (addFormatsModule as unknown as { default?: typeof addFormatsModule }).default ?? addFormatsModule;
  const ajv = new (Ajv2020 as unknown as new (o: object) => any)({ allErrors: true, strict: false });
  (addFormats as unknown as (a: unknown) => void)(ajv);
  ajv.addSchema({ components: contract.components }, 'api');
  const matches = (name: string, value: unknown) => {
    const validate = ajv.getSchema(`api#/components/schemas/${name}`);
    assert.ok(validate(JSON.parse(JSON.stringify(value))), JSON.stringify(validate.errors));
  };

  const SECRET = 'gateway-secret';
  const request = (
    userId: string,
    role: string,
    extra: { query?: unknown; body?: unknown; raw?: string; headers?: object } = {},
  ) =>
    Object.assign(Readable.from(extra.raw === undefined ? [] : [Buffer.from(extra.raw)]), {
      headers: {
        'x-gateway-secret': SECRET,
        'x-user-id': userId,
        'x-user-role': role,
        'idempotency-key': randomUUID(),
        ...extra.headers,
      },
      query: extra.query ?? {},
      body: extra.body,
    }) as unknown as DeadLetterRequest;
  const reason = { reason: REASON };
  let api: DeadLetterApi;
  beforeEach(() => {
    api = new DeadLetterApi(letters, SECRET);
  });

  it('answers in the contract shape, never with the payload', async () => {
    const id = await dead(MONEY);
    await dead(PLAIN, 'broken');

    const page = await api.list(request(ADMIN, 'ADMIN'));
    matches('DeadLetterPage', page);
    assert.deepEqual([page.page, page.size, page.totalElements, page.totalPages], [0, 20, 2, 1]);
    assert.doesNotMatch(JSON.stringify(page), /personal data|"body"|"properties"/);

    const proposed = await api.replay(request(OPERATOR, 'OPERATOR', { body: reason }), id.toUpperCase());
    matches('DeadLetter', proposed);
    assert.equal(proposed.status, 'PROPOSED');
    const decided = await api.decide(request(ADMIN, 'ADMIN', { raw: JSON.stringify({ approve: true, ...reason }) }), id);
    matches('DeadLetter', decided);
    assert.equal(decided.status, 'REPLAYED');
    assert.doesNotMatch(JSON.stringify([proposed, decided]), /personal data|"body"|"properties"/);
  });

  it('filters and pages', async () => {
    await dead(MONEY);
    await dead(PLAIN);
    const list = (query: object) => api.list(request(OPERATOR, 'buyer, operator', { query }));
    assert.equal((await list({ queue: PLAIN })).totalElements, 1);
    assert.equal((await list({ status: 'PARKED' })).totalElements, 0);
    const second = await list({ page: '1', size: '1' });
    assert.deepEqual([second.content.length, second.totalPages], [1, 2]);
    for (const query of [
      { status: 'CLOSED' },
      { status: ['OPEN', 'PARKED'] },
      { queue: 'q'.repeat(201) },
      { page: '-1' },
      { page: 'x' },
      { size: '0' },
      { size: '101' },
    ]) {
      await assert.rejects(list(query), refusal(400, 'VALIDATION_ERROR'), JSON.stringify(query));
    }
  });

  it('each operation has its own role, no fallback', async () => {
    const id = await dead(PLAIN);
    const decision = { approve: true, ...reason };
    const calls: Array<[string[], (role: string) => Promise<unknown>]> = [
      [['OPERATOR', 'ADMIN'], (role) => api.list(request(ADMIN, role))],
      [['OPERATOR'], (role) => api.replay(request(ADMIN, role, { body: reason }), id)],
      [['OPERATOR'], (role) => api.park(request(ADMIN, role, { body: reason }), id)],
      [['ADMIN'], (role) => api.decide(request(ADMIN, role, { body: decision }), id)],
    ];
    for (const [allowed, call] of calls) {
      for (const role of ['OPERATOR', 'ADMIN', 'ARBITRATOR', 'INSPECTOR', 'BUYER', 'SELLER', '']) {
        const refused = await call(role).then(
          () => false,
          (err: DeadLetterError) => err.status === 403 && err.code === 'ROLE_FORBIDDEN',
        );
        assert.equal(refused, !allowed.includes(role), `${call} as ${role}`);
      }
    }
  });

  it('401 without the gateway identity, before the body is read, and always with an empty secret', async () => {
    const UNAUTHORIZED = refusal(401, 'UNAUTHORIZED');
    for (const headers of [
      { 'x-gateway-secret': undefined },
      { 'x-gateway-secret': 'guess' },
      { 'x-user-id': undefined },
      { 'x-user-id': 'op-1' },
    ]) {
      const req = request(OPERATOR, 'OPERATOR', { raw: '{}', headers });
      await assert.rejects(api.replay(req, randomUUID()), UNAUTHORIZED);
      assert.equal(req.readableDidRead, false);
    }
    const closed = new DeadLetterApi(letters, '');
    await assert.rejects(closed.list(request(ADMIN, 'ADMIN', { headers: { 'x-gateway-secret': '' } })), UNAUTHORIZED);
  });

  it('400 for a bad id, key or body', async () => {
    const id = await dead(PLAIN);
    const replay = (extra: object, target = id) => api.replay(request(OPERATOR, 'OPERATOR', extra), target);
    const INVALID = refusal(400, 'VALIDATION_ERROR');
    await assert.rejects(replay({ body: reason }, 'x'), INVALID);
    await assert.rejects(replay({ body: reason, headers: { 'idempotency-key': undefined } }), INVALID);
    for (const body of [null, [], 'text', {}, { reason: 'too short' }, { reason: ' '.repeat(20) }, { reason: 7 }]) {
      await assert.rejects(replay({ body }), INVALID, JSON.stringify(body));
    }
    await assert.rejects(replay({ body: { reason: 'x'.repeat(501) } }), INVALID);
    await assert.rejects(replay({ body: { ...reason, approve: true } }), INVALID);
    for (const raw of ['', '{', `"${'x'.repeat(17_000)}"`]) await assert.rejects(replay({ raw }), INVALID, raw);
    await assert.rejects(api.decide(request(ADMIN, 'ADMIN', { body: reason }), id), INVALID);
    assert.equal(store.committed.actions.length, 0);
  });
});
