/**
 * RabbitMQ topology for analytics-service.
 *
 * Analytics is non-critical (analytics design §1, Verification Matrix #23):
 *  - producers (contract-service) publish to their own exchange and never wait for analytics;
 *  - each subscribed event gets a DURABLE queue bound to that exchange, so while analytics is
 *    down messages accumulate there and are consumed (caught up) when it comes back;
 *  - queues have NO length limit / reject-publish overflow, which could otherwise push back on
 *    producers; failed messages go to a per-queue DLQ (same pattern as the Java services).
 */

import { STAFF_ACCOUNT_CHANGED, USER_EXCHANGE } from '@agricontract/eventing';
import { INGESTED_EVENT_TYPES } from '../../domain/ingestedEvents';

/** Exchange used by contract-service for contract.* and milestone.* events (see its OutboxPoller). */
export const CONTRACTS_EXCHANGE = 'agricontract.contracts';
export const ANALYTICS_DLX = 'agricontract.analytics.dlx';
export const QUEUE_PREFIX = 'analytics-svc';

export interface Subscription {
  eventType: string;
  exchange: string;
}

/** One durable queue per ingested event, bound to the exchange of the service that publishes it. */
export const SUBSCRIPTIONS: readonly Subscription[] = INGESTED_EVENT_TYPES.map((eventType) => ({
  eventType,
  exchange: CONTRACTS_EXCHANGE,
}));

/** Every queue of this service. user.staff_account_changed is not ingested: it cancels a locked OPERATOR's replays. */
export const CONSUMED: readonly Subscription[] = [
  ...SUBSCRIPTIONS,
  { eventType: STAFF_ACCOUNT_CHANGED, exchange: USER_EXCHANGE },
];

export function queueName(eventType: string): string {
  return `${QUEUE_PREFIX}.${eventType}`;
}

/** Queues whose replay an OPERATOR proposes and an ADMIN approves (data-governance design §8b.1). */
export const APPROVAL_QUEUES: readonly string[] = ['contract.terminated', STAFF_ACCOUNT_CHANGED].map(queueName);

export function deadLetterQueueName(eventType: string): string {
  return `${queueName(eventType)}.dlq`;
}

/** Arguments for a main queue. Kept explicit so a test can prove nothing here can block producers. */
export function queueArguments(): Record<string, unknown> {
  return { 'x-dead-letter-exchange': ANALYTICS_DLX };
}

/** Subset of an amqplib Channel used to declare topology. */
export interface TopologyChannel {
  assertExchange(exchange: string, type: string, options?: { durable?: boolean; autoDelete?: boolean }): Promise<unknown>;
  assertQueue(queue: string, options?: { durable?: boolean; arguments?: Record<string, unknown> }): Promise<unknown>;
  bindQueue(queue: string, source: string, pattern: string): Promise<unknown>;
}

/** Idempotent: safe to run on every start (RabbitMQ asserts are no-ops when already declared). */
export async function declareTopology(
  channel: TopologyChannel,
  subscriptions: readonly Subscription[] = CONSUMED,
): Promise<void> {
  // Same declaration as the Java services (TopicExchange durable=true, autoDelete=false).
  for (const exchange of new Set(subscriptions.map((s) => s.exchange))) {
    await channel.assertExchange(exchange, 'topic', { durable: true, autoDelete: false });
  }
  await channel.assertExchange(ANALYTICS_DLX, 'direct', { durable: true, autoDelete: false });

  for (const { eventType, exchange } of subscriptions) {
    const queue = queueName(eventType);
    const dlq = deadLetterQueueName(eventType);
    await channel.assertQueue(queue, { durable: true, arguments: queueArguments() });
    await channel.assertQueue(dlq, { durable: true });
    await channel.bindQueue(queue, exchange, eventType);
    // Dead-lettering keeps the routing key: the eventType, or the queue's own name after a replay.
    await channel.bindQueue(dlq, ANALYTICS_DLX, eventType);
    await channel.bindQueue(dlq, ANALYTICS_DLX, queue);
  }
}

/** Exchange analytics publishes to (routing key = eventType), e.g. analytics.structuring_pattern_detected. */
export const ANALYTICS_EXCHANGE = 'agricontract.analytics';

/** A consumer queue analytics declares before its owner exists, exactly as the owner will declare it. */
export interface QueueDeclaredAhead {
  queue: string;
  eventType: string;
  /** The owner's dead-letter exchange (direct); its DLQ is bound there by eventType. */
  deadLetterExchange: string;
}

/**
 * Consumers of analytics.structuring_pattern_detected (golden-flow-events.yaml x-consumers) that do not consume
 * it yet. Without a bound queue the broker drops the event; with these, patterns detected before reputation-service
 * (ELEVATED_RISK, design §8) and bank-service (report to the authority, design §3.4b) consume them wait here.
 * Same pattern as contract-service's ConsumerQueuesDeclaredAhead; remove an entry once its owner declares it.
 */
export const QUEUES_DECLARED_AHEAD: readonly QueueDeclaredAhead[] = [
  {
    queue: 'reputation-svc.analytics.structuring_pattern_detected',
    eventType: 'analytics.structuring_pattern_detected',
    deadLetterExchange: 'agricontract.reputation.dlx',
  },
  {
    queue: 'bank-svc.analytics.structuring_pattern_detected',
    eventType: 'analytics.structuring_pattern_detected',
    deadLetterExchange: 'agricontract.bank.dlx',
  },
];

/** The publish side: the analytics exchange and the consumer queues declared ahead. Idempotent. */
export async function declarePublishTopology(
  channel: TopologyChannel,
  ahead: readonly QueueDeclaredAhead[] = QUEUES_DECLARED_AHEAD,
): Promise<void> {
  await channel.assertExchange(ANALYTICS_EXCHANGE, 'topic', { durable: true, autoDelete: false });
  for (const { queue, eventType, deadLetterExchange } of ahead) {
    await channel.assertExchange(deadLetterExchange, 'direct', { durable: true, autoDelete: false });
    await channel.assertQueue(queue, { durable: true, arguments: { 'x-dead-letter-exchange': deadLetterExchange } });
    await channel.assertQueue(`${queue}.dlq`, { durable: true });
    await channel.bindQueue(queue, ANALYTICS_EXCHANGE, eventType);
    await channel.bindQueue(`${queue}.dlq`, deadLetterExchange, eventType);
  }
}
