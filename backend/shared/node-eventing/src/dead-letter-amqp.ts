import {
  consumeEvents,
  publishConfirmed,
  type AmqpChannelLike,
  type AmqpConfirmChannelLike,
  type AmqpMessageLike,
  type MessageConsumer,
} from './amqp.js';
import { messageCorrelationId, runWithCorrelationId } from './correlation.js';
import type { DeadLetters, DeadMessage, StoredDeadLetter } from './dead-letter.js';
import { UUID_PATTERN, isPlainObject, isRfc3339DateTime, parseEnvelope } from './envelope.js';
import { NonRetryableError } from './errors.js';
import { consoleLogger, type Logger } from './ports.js';

/** A replayed message arrives with its queue name as routing key; this header keeps the key it was published with. */
export const ORIGINAL_ROUTING_KEY_HEADER = 'x-original-routing-key';
/** Added by RabbitMQ when it dead-letters; not part of the message that was published. */
const DEATH_HEADERS = /^x-(first-|last-)?death/;
/** Properties a replay keeps. Not `userId` (the broker checks it against the connection) nor `expiration`. */
const KEPT_PROPERTIES = [
  'contentType',
  'contentEncoding',
  'headers',
  'priority',
  'correlationId',
  'replyTo',
  'messageId',
  'timestamp',
  'type',
  'appId',
] as const;

export const STAFF_ACCOUNT_CHANGED = 'user.staff_account_changed';
/** user-service's outbox exchange, which STAFF_ACCOUNT_CHANGED is published to. */
export const USER_EXCHANGE = 'agricontract.user';
const STAFF_ACTIONS: readonly unknown[] = ['CREATED', 'LOCKED', 'UNLOCKED', 'LICENCE_SHORTENED'];

export function toDeadMessage(queue: string, msg: AmqpMessageLike, now = new Date()): DeadMessage {
  const received = (msg.properties ?? {}) as Record<string, unknown>;
  const properties = Object.fromEntries(KEPT_PROPERTIES.map((name) => [name, received[name]]));
  const headers = (received.headers ?? {}) as Record<string, unknown>;
  const original = headers[ORIGINAL_ROUTING_KEY_HEADER];
  // x-death[0] is the latest death; amqplib reads its time as { '!': 'timestamp', value: seconds }.
  const death = (headers['x-death'] as Array<{ time?: { value?: unknown } }> | undefined)?.[0]?.time?.value;
  return {
    queue,
    originalRoutingKey: typeof original === 'string' ? original : (msg.fields?.routingKey ?? ''),
    ...envelopeFields(msg.content),
    body: msg.content,
    properties,
    failedAt: typeof death === 'number' ? new Date(death * 1000) : now,
  };
}

/** Read leniently: a message off the envelope contract can be replayed once its consumer is fixed, if it has an eventId. */
function envelopeFields(body: Buffer): Pick<DeadMessage, 'eventId' | 'eventType' | 'correlationId' | 'occurredAt'> {
  let value: unknown;
  try {
    value = JSON.parse(body.toString('utf8'));
  } catch {
    value = null;
  }
  const envelope = isPlainObject(value) ? value : {};
  const text = (name: string): string | null => {
    const field = envelope[name];
    return typeof field === 'string' && field.length > 0 && field.length <= 255 ? field : null;
  };
  const eventId = text('eventId');
  const occurredAt = text('occurredAt');
  return {
    eventId: eventId !== null && UUID_PATTERN.test(eventId) ? eventId : null,
    eventType: text('eventType'),
    correlationId: text('correlationId'),
    occurredAt: occurredAt !== null && occurredAt.length <= 64 && isRfc3339DateTime(occurredAt) ? occurredAt : null,
  };
}

/** Sends the message to its own queue only (default exchange), byte for byte, and waits for the confirm. */
export function resendDeadLetter(channel: AmqpConfirmChannelLike, letter: StoredDeadLetter): Promise<void> {
  const { headers, ...properties } = letter.properties as { headers?: Record<string, unknown> };
  const published = Object.entries(headers ?? {}).filter(([name]) => !DEATH_HEADERS.test(name));
  return publishConfirmed(channel, '', letter.queue, letter.body, {
    ...properties,
    persistent: true,
    headers: { ...Object.fromEntries(published), [ORIGINAL_ROUTING_KEY_HEADER]: letter.originalRoutingKey },
  });
}

/** user.staff_account_changed: a locked proposer loses their pending proposals. */
export function staffAccountConsumer(
  queue: string,
  letters: Pick<DeadLetters<unknown>, 'cancelProposalsOf'>,
): MessageConsumer {
  return {
    consumerName: queue,
    async handleMessage(body) {
      const envelope = parseEnvelope(body);
      const { userId, action } = envelope.payload;
      if (envelope.eventType !== STAFF_ACCOUNT_CHANGED || envelope.producer !== 'user-service') {
        throw new NonRetryableError(`${envelope.eventId}: ${envelope.eventType} from ${envelope.producer}`);
      }
      if (typeof userId !== 'string' || !UUID_PATTERN.test(userId) || !STAFF_ACTIONS.includes(action)) {
        throw new NonRetryableError(`${envelope.eventId}: userId or action off the contract`);
      }
      if (action === 'LOCKED') await letters.cancelProposalsOf(userId.toLowerCase(), envelope.eventId);
      return { status: 'PROCESSED', envelope };
    },
  };
}

export interface DeadLetterIntakeOptions {
  channel: AmqpChannelLike;
  /** Every consumer queue of the service, without `.dlq`, `staffQueue` included. */
  queues: readonly string[];
  /** Queue of user.staff_account_changed; only for a service with approval queues. */
  staffQueue?: string;
  letters: Pick<DeadLetters<unknown>, 'record' | 'cancelProposalsOf'>;
  logger?: Logger;
  /** Wait before a message that could not be stored goes back to its DLQ. */
  retryDelayMs?: number;
}

/**
 * Moves every message of every `<queue>.dlq` into `dead_letter`, acked only once stored, and follows staff locks.
 * Call it on each new channel, with a prefetch set. `stop()` cancels the consumers and waits for the message in hand.
 */
export async function startDeadLetterIntake(options: DeadLetterIntakeOptions): Promise<{ stop(): Promise<void> }> {
  const { channel, letters, staffQueue, retryDelayMs = 5_000 } = options;
  const logger = options.logger ?? consoleLogger;
  let stopped = false;

  const settle = (action: () => void): void => {
    try {
      action();
    } catch {
      // Channel closed: the broker delivers the message again, at worst one more failure is counted.
    }
  };
  const move = async (queue: string, msg: AmqpMessageLike): Promise<void> => {
    if (stopped) return; // stays unacked: back in the DLQ once the channel closes
    try {
      await letters.record(toDeadMessage(queue, msg));
    } catch (err) {
      logger.error('Dead letter not stored, it stays in the DLQ', {
        queue: `${queue}.dlq`,
        error: err instanceof Error ? err.message : String(err),
      });
      await new Promise((resolve) => setTimeout(resolve, retryDelayMs));
      settle(() => channel.nack(msg, false, true));
      return;
    }
    settle(() => channel.ack(msg));
  };

  // One at a time, so that a long DLQ does not take the connection pool from the service's own consumers.
  let last: Promise<void> = Promise.resolve();
  const tags: string[] = [];
  for (const queue of options.queues) {
    const { consumerTag } = await channel.consume(
      `${queue}.dlq`,
      (msg) => {
        if (!msg) return;
        last = last.then(() => runWithCorrelationId(messageCorrelationId(msg.content), () => move(queue, msg)));
      },
      { noAck: false },
    );
    tags.push(consumerTag);
  }
  if (staffQueue) {
    const consumer = staffAccountConsumer(staffQueue, letters);
    tags.push(await consumeEvents({ channel, queue: staffQueue, consumer, logger }));
  }
  return {
    async stop() {
      stopped = true;
      for (const tag of tags) await channel.cancel?.(tag).catch(() => undefined);
      await last;
    },
  };
}
