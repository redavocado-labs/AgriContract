import { STAFF_ACCOUNT_CHANGED, USER_EXCHANGE } from '@agricontract/eventing';
import type { Channel } from 'amqplib';
import { CONVERSATION_EXCHANGE } from './chain-head-envelope';

/*
 * RabbitMQ topology of conversation-service (design §5): one durable queue
 * per consumed event type, `conversation-svc.<routingKey>`, dead-lettered to
 * its own DLX `agricontract.conversation.dlx` and a `.dlq` per queue, as the
 * node-eventing README describes. Any option that differs from a queue
 * already on the broker makes it answer PRECONDITION_FAILED: keep them explicit.
 */

export const DLX = 'agricontract.conversation.dlx';

export const TOPOLOGY = [
  {
    exchange: 'agricontract.contracts',
    producer: 'contract-service',
    routingKeys: [
      'contract.created',
      'contract.signed',
      'contract.activated',
      'contract.withdrawn',
      'contract.terminated',
      'contract.settled',
      'contract.activation_failed',
      'contract.terms_revised',
    ],
  },
  {
    // rfq-service's outbox exchange. rfq-service is not built yet and no
    // document names its exchange; this follows agricontract.<domain>
    // (raised on #840).
    exchange: 'agricontract.rfq',
    producer: 'rfq-service',
    routingKeys: ['rfq.listing_introduced', 'rfq.updated', 'rfq.closed'],
  },
] as const;

export type RoutingKey = (typeof TOPOLOGY)[number]['routingKeys'][number];

export const routingKeys = (): RoutingKey[] =>
  TOPOLOGY.flatMap((row) => [...row.routingKeys]);

export const producerOf = (routingKey: RoutingKey): string =>
  TOPOLOGY.find((row) =>
    (row.routingKeys as readonly string[]).includes(routingKey),
  )!.producer;

export const queueName = (routingKey: RoutingKey): string =>
  `conversation-svc.${routingKey}`;

/** user.staff_account_changed: a locked OPERATOR loses their replay proposals (DeadLetterIntake). */
export const STAFF_ACCOUNT_QUEUE = `conversation-svc.${STAFF_ACCOUNT_CHANGED}`;

export const consumedQueues = (): string[] => [
  ...routingKeys().map(queueName),
  STAFF_ACCOUNT_QUEUE,
];

export const dlqNames = (): string[] =>
  consumedQueues().map((queue) => `${queue}.dlq`);

export type TopologyChannel = Pick<
  Channel,
  'assertExchange' | 'assertQueue' | 'bindQueue'
>;

export async function declareTopology(channel: TopologyChannel): Promise<void> {
  await channel.assertExchange(DLX, 'direct', {
    durable: true,
    autoDelete: false,
  });
  const staff = {
    exchange: USER_EXCHANGE,
    routingKeys: [STAFF_ACCOUNT_CHANGED],
  };
  for (const row of [...TOPOLOGY, staff]) {
    await channel.assertExchange(row.exchange, 'topic', {
      durable: true,
      autoDelete: false,
    });
    for (const routingKey of row.routingKeys) {
      const queue = `conversation-svc.${routingKey}`;
      const dlq = `${queue}.dlq`;
      await channel.assertQueue(queue, {
        durable: true,
        arguments: { 'x-dead-letter-exchange': DLX },
      });
      await channel.assertQueue(dlq, { durable: true });
      await channel.bindQueue(queue, row.exchange, routingKey);
      await channel.bindQueue(dlq, DLX, routingKey);
      // A replayed message carries its queue's own name as routing key.
      await channel.bindQueue(dlq, DLX, queue);
    }
  }
  // Our own outbox exchange (conversation.chain_head_recorded → audit-service, D151).
  await channel.assertExchange(CONVERSATION_EXCHANGE, 'topic', {
    durable: true,
    autoDelete: false,
  });
}
