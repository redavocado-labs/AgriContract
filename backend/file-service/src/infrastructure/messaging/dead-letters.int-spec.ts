/**
 * Dead letters through real RabbitMQ and MySQL (npm run test:int, as CI runs
 * it): a scan job dies, is stored, replayed, dies again and is replayed again.
 * The test plays the scan consumer, so no scan worker runs here, and no other
 * file-service may consume file-service.virus-scan meanwhile.
 */
import { randomUUID } from 'node:crypto';
import { ConfigModule } from '@nestjs/config';
import { Test, type TestingModule } from '@nestjs/testing';
import {
  connect,
  type Channel,
  type ChannelModel,
  type ConsumeMessage,
} from 'amqplib';
import type { Pool } from 'mysql2/promise';
import { FILES_EXCHANGE } from '../../application/file-events';
import { validate } from '../../config/env.validation';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { PersistenceModule } from '../persistence/persistence.module';
import { AMQP_CONNECT, AmqpService } from './amqp.service';
import { DeadLetterIntake } from './dead-letter.intake';
import { VIRUS_SCAN_DLQ, VIRUS_SCAN_QUEUE } from './topology';

const KEY = 'file.uploaded.direct';
const WAIT_MS = 20_000;
jest.setTimeout(WAIT_MS * 3);

async function until<T>(read: () => T | Promise<T>): Promise<NonNullable<T>> {
  const deadline = Date.now() + WAIT_MS;
  for (;;) {
    const value = await read();
    if (value) return value;
    if (Date.now() > deadline) throw new Error('timed out waiting');
    await new Promise((r) => setTimeout(r, 50));
  }
}

describe('dead letters on real RabbitMQ and MySQL', () => {
  let moduleRef: TestingModule;
  let intake: DeadLetterIntake;
  let broker: ChannelModel;
  let channel: Channel;
  const delivered: ConsumeMessage[] = [];
  const stored: string[] = [];

  beforeAll(async () => {
    const env = {
      GATEWAY_INTERNAL_SECRET: 'it',
      SERVICE_INTERNAL_SECRET: 'it',
      ...process.env,
    };
    moduleRef = await Test.createTestingModule({
      imports: [
        ConfigModule.forRoot({
          isGlobal: true,
          ignoreEnvFile: true,
          validate: () => validate(env),
        }),
        PersistenceModule,
      ],
      providers: [
        { provide: AMQP_CONNECT, useValue: connect },
        AmqpService,
        DeadLetterIntake,
      ],
    }).compile();
    moduleRef.useLogger(false);
    await moduleRef.init();
    intake = moduleRef.get(DeadLetterIntake);
    await until(() => moduleRef.get(AmqpService).channels());

    const { rabbitmq } = validate(env);
    broker = await connect({
      hostname: rabbitmq.host,
      port: rabbitmq.port,
      username: rabbitmq.username,
      password: rabbitmq.password,
    });
    channel = await broker.createChannel();
    await channel.consume(VIRUS_SCAN_QUEUE, (msg) => {
      if (msg) delivered.push(msg);
    });
  });

  afterAll(async () => {
    try {
      await broker?.close();
      const pool = moduleRef.get<Pool>(MYSQL_POOL);
      if (stored.length > 0) {
        for (const table of ['dead_letter_action', 'dead_letter']) {
          await pool.query(`DELETE FROM ${table} WHERE dead_letter_id IN (?)`, [
            stored,
          ]);
        }
      }
    } finally {
      await moduleRef.close();
    }
  });

  const command = (deadLetterId: string) => ({
    deadLetterId,
    actorId: randomUUID(),
    actorRole: 'OPERATOR',
    idempotencyKey: randomUUID(),
    reason: 'Storage is back',
  });
  const letterOf = async (eventId: string | null, failureCount = 1) => {
    const { content } = await intake.letters.page(
      { status: 'OPEN', queue: VIRUS_SCAN_QUEUE },
      0,
      100,
    );
    return content.find(
      (l) =>
        l.eventId === eventId &&
        l.failureCount === failureCount &&
        (eventId !== null || !stored.includes(l.deadLetterId)),
    );
  };
  const next = (count: number) => until(() => delivered[count - 1]);

  it('keeps bytes, eventId and routing key over two failures; the third delivery is acked', async () => {
    const eventId = randomUUID();
    // Odd spacing on purpose: a replay must not re-serialize the message.
    const body = Buffer.from(
      `{ "eventId":"${eventId}",  "eventType":"${KEY}", "note":"Lô cà phê" }`,
    );
    channel.publish(FILES_EXCHANGE, KEY, body, {
      messageId: eventId,
      type: KEY,
      contentType: 'application/json',
      headers: { producer: 'file-service' },
    });

    channel.nack(await next(1), false, false);
    const first = await until(() => letterOf(eventId));
    stored.push(first.deadLetterId);
    expect(first).toMatchObject({
      queue: VIRUS_SCAN_QUEUE,
      originalRoutingKey: KEY,
      eventType: KEY,
      approvalRequired: false,
    });
    expect((await channel.checkQueue(VIRUS_SCAN_DLQ)).messageCount).toBe(0);

    await intake.letters.replay(command(first.deadLetterId));
    const second = await next(2);
    expect(second.content.equals(body)).toBe(true);
    expect(second.fields).toMatchObject({
      exchange: '',
      routingKey: VIRUS_SCAN_QUEUE,
    });
    expect(second.properties).toMatchObject({ messageId: eventId, type: KEY });
    expect(second.properties.headers).toEqual({
      producer: 'file-service',
      'x-original-routing-key': KEY,
    });

    // Dead again, now with the queue name as routing key: the same row reopens.
    channel.nack(second, false, false);
    const again = await until(() => letterOf(eventId, 2));
    expect(again).toMatchObject({
      deadLetterId: first.deadLetterId,
      originalRoutingKey: KEY,
      lastReason: 'Storage is back',
    });

    await intake.letters.replay(command(first.deadLetterId));
    const third = await next(3);
    expect(third.content.equals(body)).toBe(true);
    channel.ack(third);
  });

  it('stores a message that is not an envelope, to be parked', async () => {
    const count = delivered.length;
    channel.publish(FILES_EXCHANGE, KEY, Buffer.from('not json'));
    channel.nack(await next(count + 1), false, false);

    const { deadLetterId } = await until(() => letterOf(null));
    stored.push(deadLetterId);
    await expect(
      intake.letters.replay(command(deadLetterId)),
    ).rejects.toMatchObject({ code: 'DEAD_LETTER_STATE_CONFLICT' });
    await expect(
      intake.letters.park(command(deadLetterId)),
    ).resolves.toMatchObject({ status: 'PARKED', eventId: null });
  });

  it('without a broker a replay is refused with 503 and stays OPEN', async () => {
    const eventId = randomUUID();
    const count = delivered.length;
    channel.publish(
      FILES_EXCHANGE,
      KEY,
      Buffer.from(`{"eventId":"${eventId}"}`),
    );
    channel.nack(await next(count + 1), false, false);
    const { deadLetterId } = await until(() => letterOf(eventId));
    stored.push(deadLetterId);

    await intake.beforeApplicationShutdown();
    await moduleRef.get(AmqpService).onApplicationShutdown();

    await expect(
      intake.letters.replay(command(deadLetterId)),
    ).rejects.toMatchObject({ status: 503 });
    expect(await letterOf(eventId)).toBeDefined();
  });
});
