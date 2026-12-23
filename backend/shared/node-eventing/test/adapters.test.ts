import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { AmqpConfirmPublisher, consumeEvents } from '../src/amqp.js';
import { createEnvelope } from '../src/envelope.js';
import {
  MysqlOutboxStore,
  MysqlProcessedEventStore,
  MysqlTransactionRunner,
  type MysqlConnectionLike,
} from '../src/mysql.js';
import { toPublishMessage } from '../src/outbox.js';
import { FakeConfirmChannel } from './fakes.js';

class RecordingConnection implements MysqlConnectionLike {
  calls: Array<{ sql: string; values?: unknown[] }> = [];
  log: string[] = [];
  nextRows: unknown = [];
  nextError: unknown = undefined;

  async query(sql: string, values?: unknown[]): Promise<[unknown, unknown]> {
    this.calls.push({ sql, values });
    if (this.nextError) {
      const e = this.nextError;
      this.nextError = undefined;
      throw e;
    }
    return [this.nextRows, []];
  }
  async beginTransaction() {
    this.log.push('begin');
  }
  async commit() {
    this.log.push('commit');
  }
  async rollback() {
    this.log.push('rollback');
  }
  release() {
    this.log.push('release');
  }
}

const env = createEnvelope({
  eventType: 'file.ready',
  producer: 'file-service',
  aggregateId: 'f-1',
  payload: { fileId: 'f-1' },
});

describe('MysqlTransactionRunner', () => {
  it('commits and releases on success', async () => {
    const conn = new RecordingConnection();
    const runner = new MysqlTransactionRunner({ getConnection: async () => conn });
    assert.equal(await runner.inTransaction(async () => 42), 42);
    assert.deepEqual(conn.log, ['begin', 'commit', 'release']);
  });

  it('rolls back, releases and rethrows on failure', async () => {
    const conn = new RecordingConnection();
    const runner = new MysqlTransactionRunner({ getConnection: async () => conn });
    await assert.rejects(
      runner.inTransaction(async () => {
        throw new Error('boom');
      }),
      /boom/,
    );
    assert.deepEqual(conn.log, ['begin', 'rollback', 'release']);
  });
});

describe('MysqlOutboxStore', () => {
  it('inserts the full envelope as JSON with PENDING status', async () => {
    const conn = new RecordingConnection();
    await new MysqlOutboxStore().insert(conn, env);
    const call = conn.calls[0];
    assert.match(call!.sql, /INSERT INTO `event_outbox`/);
    assert.deepEqual(call!.values?.slice(0, 3), [env.eventId, env.eventType, env.aggregateId]);
    assert.deepEqual(JSON.parse(call!.values?.[3] as string), env);
  });

  it('claims PENDING rows in id order with SKIP LOCKED and parses JSON from either driver shape', async () => {
    const conn = new RecordingConnection();
    conn.nextRows = [
      { id: '7', event_id: env.eventId, event_type: env.eventType, aggregate_id: 'f-1', envelope: JSON.stringify(env), attempts: '2' },
      { id: 8, event_id: env.eventId, event_type: env.eventType, aggregate_id: 'f-1', envelope: env, attempts: 0 },
    ];
    const rows = await new MysqlOutboxStore().claimPending(conn, 10);
    assert.match(conn.calls[0]!.sql, /WHERE status = 'PENDING' ORDER BY id LIMIT \? FOR UPDATE SKIP LOCKED/);
    assert.deepEqual(conn.calls[0]!.values, [10]);
    assert.equal(rows[0]!.id, 7);
    assert.equal(rows[0]!.attempts, 2);
    assert.deepEqual(rows[0]!.envelope, env);
    assert.deepEqual(rows[1]!.envelope, env);
  });

  it('supports a custom table name but rejects SQL injection', () => {
    assert.doesNotThrow(() => new MysqlOutboxStore({ table: 'analytics_outbox' }));
    assert.throws(() => new MysqlOutboxStore({ table: 'x; DROP TABLE y' }));
  });

  it('marks published and counts stale rows using the DB clock', async () => {
    const conn = new RecordingConnection();
    const store = new MysqlOutboxStore();
    await store.markPublished(conn, 7);
    assert.match(conn.calls[0]!.sql, /status = 'PUBLISHED', published_at = CURRENT_TIMESTAMP\(3\)/);
    conn.nextRows = [{ c: '3' }];
    assert.equal(await store.countPendingOlderThan(conn, 300_000), 3);
    assert.deepEqual(conn.calls[1]!.values, [300_000_000]);
  });
});

describe('MysqlProcessedEventStore', () => {
  it('returns true when the marker row is inserted', async () => {
    const conn = new RecordingConnection();
    assert.equal(await new MysqlProcessedEventStore().tryMarkProcessed(conn, 'c1', env), true);
    assert.deepEqual(conn.calls[0]!.values, ['c1', env.eventId, env.eventType]);
  });

  it('returns false on duplicate key (already processed)', async () => {
    const conn = new RecordingConnection();
    conn.nextError = Object.assign(new Error("Duplicate entry 'c1-...' for key 'PRIMARY'"), {
      code: 'ER_DUP_ENTRY',
      errno: 1062,
    });
    assert.equal(await new MysqlProcessedEventStore().tryMarkProcessed(conn, 'c1', env), false);
  });

  it('rethrows any other database error', async () => {
    const conn = new RecordingConnection();
    conn.nextError = Object.assign(new Error('Lock wait timeout'), { code: 'ER_LOCK_WAIT_TIMEOUT', errno: 1205 });
    await assert.rejects(new MysqlProcessedEventStore().tryMarkProcessed(conn, 'c1', env), /Lock wait timeout/);
  });
});

describe('AmqpConfirmPublisher', () => {
  const row = { id: 1, eventId: env.eventId, eventType: env.eventType, aggregateId: 'f-1', envelope: env, attempts: 0 };
  const message = toPublishMessage('agricontract.files', row);

  it('publishes mandatory persistent JSON with messageId/type and resolves on broker ack', async () => {
    const channel = new FakeConfirmChannel();
    channel.boundKeys.add('file.ready');
    await new AmqpConfirmPublisher(channel).publish(message);
    const [seen] = channel.published;
    assert.equal(seen?.exchange, 'agricontract.files');
    assert.equal(seen?.routingKey, 'file.ready');
    assert.equal(seen?.options.mandatory, true);
    assert.equal(seen?.options.persistent, true);
    assert.equal(seen?.options.contentType, 'application/json');
    assert.equal(seen?.options.messageId, env.eventId);
    assert.equal(seen?.options.type, 'file.ready');
  });

  it('rejects when the broker nacks', async () => {
    const channel = new FakeConfirmChannel();
    channel.boundKeys.add('file.ready');
    channel.nack = new Error('nack');
    await assert.rejects(new AmqpConfirmPublisher(channel).publish(message), /nack/);
  });

  it('rejects a message no queue is bound for, although the broker acks it', async () => {
    await assert.rejects(
      new AmqpConfirmPublisher(new FakeConfirmChannel()).publish(message),
      /^Error: Unroutable: no queue bound for routing key file\.ready$/,
    );
  });

  it('fails only the returned message when two are in flight on one channel', async () => {
    const channel = new FakeConfirmChannel();
    channel.boundKeys.add('file.ready');
    const [routed, unrouted] = await Promise.allSettled([
      new AmqpConfirmPublisher(channel).publish(message),
      new AmqpConfirmPublisher(channel).publish({ ...message, routingKey: 'file.failed', messageId: 'other' }),
    ]);
    assert.equal(routed.status, 'fulfilled');
    assert.equal(unrouted.status, 'rejected');
  });

  it('rejects when the broker does not confirm within 5 s, and ignores a later confirm', async (t) => {
    t.mock.timers.enable({ apis: ['setTimeout'] });
    const channel = new FakeConfirmChannel();
    let confirm: (err: unknown) => void = () => {};
    channel.publish = (_exchange, _key, _body, _options, callback) => {
      confirm = callback;
      return true;
    };
    let outcome = 'waiting';
    const publish = new AmqpConfirmPublisher(channel).publish(message).then(
      () => (outcome = 'confirmed'),
      (err: Error) => (outcome = err.message),
    );

    t.mock.timers.tick(4_999);
    await Promise.resolve();
    assert.equal(outcome, 'waiting');
    t.mock.timers.tick(1);
    await publish;
    confirm(null);

    assert.equal(outcome, 'No publisher confirm within 5000 ms');
    assert.equal(channel.listenerCount('return'), 0);
  });

  it('leaves no return listener on the channel, whatever the outcome', async () => {
    const channel = new FakeConfirmChannel();
    const publish = () => new AmqpConfirmPublisher(channel).publish(message);
    await assert.rejects(publish(), /Unroutable/);
    channel.boundKeys.add('file.ready');
    await publish();
    channel.nack = new Error('nack');
    await assert.rejects(publish(), /nack/);
    channel.publish = () => {
      throw new Error('channel closed');
    };
    await assert.rejects(publish(), /channel closed/);
    assert.equal(channel.listenerCount('return'), 0);
  });
});

describe('consumeEvents', () => {
  it('subscribes with manual acks and ignores broker cancel (null message)', async () => {
    let registered: ((m: null) => void) | undefined;
    let opts: { noAck?: boolean } | undefined;
    const tag = await consumeEvents({
      channel: {
        async consume(_q, onMessage, o) {
          registered = onMessage as (m: null) => void;
          opts = o;
          return { consumerTag: 'ctag-1' };
        },
        ack() {},
        nack() {},
      },
      queue: 'analytics-svc.contract.signed',
      consumer: { consumerName: 'x', handleMessage: async () => ({ status: 'PROCESSED', envelope: env }) },
    });
    assert.equal(tag, 'ctag-1');
    assert.equal(opts?.noAck, false);
    assert.doesNotThrow(() => registered?.(null));
  });
});
