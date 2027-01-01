/** One correlationId through HTTP, messages and events (#1182, D185), as the Java `CorrelationIds`. */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { after, before, describe, it } from 'node:test';
import { setTimeout as delay } from 'node:timers/promises';
import { handleDelivery, type AmqpChannelLike } from '../src/amqp.js';
import {
  correlationHeaders,
  correlationMiddleware,
  currentCorrelationId,
  requestCorrelationId,
  runWithCorrelationId,
} from '../src/correlation.js';
import { startDeadLetterIntake } from '../src/dead-letter-amqp.js';
import { createEnvelope, deriveEnvelope, type EventEnvelope } from '../src/envelope.js';
import { NonRetryableError } from '../src/errors.js';
import { Outbox } from '../src/outbox.js';
import type { Logger } from '../src/ports.js';
import { FakeOutboxStore, InMemoryDb, silentLogger } from './fakes.js';

const A = 'aaaaaaaa-0000-4000-8000-000000000001';
const B = 'bbbbbbbb-0000-4000-8000-000000000002';
const UUID = /^[0-9a-f]{8}-([0-9a-f]{4}-){3}[0-9a-f]{12}$/;

const channel = {
  consume: async () => ({ consumerTag: 't' }),
  ack: () => undefined,
  nack: () => undefined,
} satisfies AmqpChannelLike;

const root = (overrides: Partial<EventEnvelope> = {}): EventEnvelope => ({
  ...createEnvelope({ eventType: 'contract.signed', producer: 'contract-service', aggregateId: 'c-1', payload: {} }),
  ...overrides,
});

describe('HTTP requests', () => {
  let server: Server;
  let url: string;
  /** What the handler saw, per path. */
  const seen = new Map<string, Array<string | undefined>>();

  before(async () => {
    server = createServer((req, res) =>
      correlationMiddleware(req, res, () => {
        const ids = [currentCorrelationId()];
        seen.set(req.url!, ids);
        const handle = async (): Promise<void> => {
          for await (const chunk of req) void chunk;
          await delay(req.url === '/slow' ? 40 : 5);
          ids.push(currentCorrelationId(), requestCorrelationId(req));
          if (req.url === '/fails') throw new Error('handler failed');
        };
        handle().then(
          () => res.end(correlationHeaders()['X-Correlation-Id']),
          () => res.writeHead(500).end(currentCorrelationId()),
        );
      }),
    );
    await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
    url = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  });
  after(() => new Promise((resolve) => server.close(resolve)));

  const call = async (path: string, id?: string) =>
    (await fetch(url + path, { method: 'POST', body: '{}', headers: id ? { 'X-Correlation-Id': id } : {} })).text();

  it('two requests at the same time keep their own id, also after awaits and in the forwarded header', async () => {
    assert.deepEqual(await Promise.all([call('/slow', A), call('/fast', B)]), [A, B]);
    assert.deepEqual(seen.get('/slow'), [A, A, A]);
    assert.deepEqual(seen.get('/fast'), [B, B, B]);
  });

  it('makes a new id when the header is missing or not a UUID, the same one on every read', async () => {
    for (const sent of [undefined, 'trace-123', `${A}, ${B}`, `${A}x`]) {
      const answered = await call('/fast', sent);
      assert.match(answered, UUID);
      assert.notEqual(answered, A);
      assert.deepEqual(seen.get('/fast'), [answered, answered, answered]);
    }
  });

  it('a failed request leaves no id behind for the next one', async () => {
    assert.equal(await call('/fails', A), A);
    assert.match(await call('/fast'), UUID);
    assert.notEqual(seen.get('/fast')![0], A);
    assert.equal(currentCorrelationId(), undefined);
    assert.deepEqual(correlationHeaders(), {});
  });
});

describe('messages', () => {
  const consume = async (body: string, behaviour: () => Promise<void> = async () => {}) => {
    const ids: Array<string | undefined> = [];
    const logged: Array<string | undefined> = [];
    const log = () => void logged.push(currentCorrelationId());
    const logger: Logger = { debug: log, info: log, warn: log, error: log };
    await handleDelivery(
      { content: Buffer.from(body) },
      {
        channel,
        queue: 'q',
        logger,
        sleep: () => delay(1),
        consumer: {
          consumerName: 'test',
          async handleMessage() {
            await delay(2);
            ids.push(currentCorrelationId());
            await behaviour();
            return { status: 'PROCESSED' };
          },
        },
      },
    );
    return { ids, logged };
  };

  it("runs the handler with the envelope's correlationId; messages at the same time keep their own", async () => {
    const [a, b] = await Promise.all([A, B].map((id) => consume(JSON.stringify(root({ correlationId: id })))));
    assert.deepEqual([a!.ids, b!.ids], [[A], [B]]);
  });

  it('uses the eventId when the correlationId is missing, null or not a UUID (D61)', async () => {
    for (const correlationId of [undefined, null, 'job-1']) {
      const event = root({ correlationId });
      assert.deepEqual((await consume(JSON.stringify(event))).ids, [event.eventId]);
    }
  });

  it('a body with neither runs without an id, also inside another one', async () => {
    for (const body of ['not json', 'null', '{"eventId":"e-1"}']) {
      assert.deepEqual((await runWithCorrelationId(A, () => consume(body))).ids, [undefined]);
    }
  });

  it('retries and their log lines keep the id, and a dead-lettered message leaves none for the next one', async () => {
    const body = JSON.stringify(root({ correlationId: A }));
    const retried = await consume(body, () => Promise.reject(new Error('database down')));
    assert.deepEqual(retried, { ids: [A, A, A], logged: [A, A, A] });
    const refused = await consume(body, () => Promise.reject(new NonRetryableError('off contract')));
    assert.deepEqual(refused, { ids: [A], logged: [A] });

    assert.equal(currentCorrelationId(), undefined);
    assert.deepEqual((await consume('{}')).ids, [undefined]);
  });

  it('the dead letter intake stores each message under its own id', async () => {
    const consumers: Array<(msg: { content: Buffer } | null) => void> = [];
    const ids: Array<string | undefined> = [];
    const intake = await startDeadLetterIntake({
      channel: {
        ...channel,
        consume: async (_queue, onMessage) => {
          consumers.push(onMessage);
          return { consumerTag: 't' };
        },
      },
      queues: ['q'],
      letters: { record: async () => void ids.push(currentCorrelationId()), cancelProposalsOf: async () => {} },
      logger: silentLogger,
    });
    for (const id of [A, B]) consumers[0]!({ content: Buffer.from(JSON.stringify(root({ correlationId: id }))) });
    consumers[0]!(null);
    await delay(5);
    await intake.stop();
    assert.deepEqual(ids, [A, B]);
  });
});

describe('events written to the outbox', () => {
  const written = async (event: EventEnvelope): Promise<EventEnvelope> => {
    const db = new InMemoryDb();
    await db.inTransaction((tx) => new Outbox(new FakeOutboxStore(db)).enqueue(tx, event));
    return db.committed.outbox[0]!.envelope;
  };

  it("a root event takes the request's id, also over one of its own", async () => {
    for (const event of [root(), root({ correlationId: null }), root({ correlationId: B, causationId: null })]) {
      assert.deepEqual(await runWithCorrelationId(A, () => written(event)), { ...event, correlationId: A });
    }
  });

  it('a derived event keeps the id it inherited', async () => {
    const derived = deriveEnvelope(
      { eventId: randomUUID(), correlationId: B },
      { eventType: 'file.ready', producer: 'file-service', aggregateId: 'f-1', payload: {} },
    );
    assert.deepEqual(await runWithCorrelationId(A, () => written(derived)), derived);
  });

  it('a scheduled job, which has no request, keeps what it set', async () => {
    const event = root({ correlationId: 'job-1' });
    assert.deepEqual(await written(event), event);
  });
});
