import { AsyncLocalStorage } from 'node:async_hooks';
import {
  Inject,
  Injectable,
  Logger,
  type BeforeApplicationShutdown,
  type OnModuleInit,
} from '@nestjs/common';
import {
  IdempotentConsumer,
  MysqlProcessedEventStore,
  MysqlTransactionRunner,
  NonRetryableError,
  consumeEvents,
  type EventEnvelope,
  type MessageConsumer,
  type MysqlConnectionLike,
  type MysqlPoolLike,
} from '@agricontract/eventing';
import type { Channel } from 'amqplib';
import {
  ConversationEventHandlers,
  InconsistentEventError,
} from '../../application/event-handlers';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { MysqlConversationStore } from '../persistence/mysql-conversation.store';
import { InMemoryPushBroker } from '../push/push-broker';
import { AmqpService } from './amqp.provider';
import {
  parseContractCreated,
  parseContractLifecycle,
  parseListingIntroduced,
  parseRfqClosed,
  parseRfqUpdated,
  parseTermsRevised,
} from './event-parsers';
import {
  producerOf,
  queueName,
  routingKeys,
  type RoutingKey,
} from './topology';

type MessagePush = Parameters<InMemoryPushBroker['publish']>[0];

type Route = (
  handlers: ConversationEventHandlers,
  tx: ReturnType<MysqlConversationStore['bind']>,
  envelope: EventEnvelope,
) => Promise<MessagePush[]>;

const lifecycle: Route = (h, tx, e) =>
  h.contractLifecycle(tx, parseContractLifecycle(e));

/** The handler of every queue; a Record over RoutingKey, so none is left out. */
export const ROUTES: Record<RoutingKey, Route> = {
  'contract.created': (h, tx, e) =>
    h.contractCreated(tx, parseContractCreated(e)),
  'contract.signed': lifecycle,
  'contract.activated': lifecycle,
  'contract.withdrawn': lifecycle,
  'contract.terminated': lifecycle,
  'contract.settled': lifecycle,
  'contract.activation_failed': lifecycle,
  'contract.terms_revised': (h, tx, e) =>
    h.termsRevised(tx, parseTermsRevised(e)),
  'rfq.listing_introduced': (h, tx, e) =>
    h.listingIntroduced(tx, parseListingIntroduced(e)),
  'rfq.updated': (h, tx, e) => h.rfqUpdated(tx, parseRfqUpdated(e)),
  'rfq.closed': (h, tx, e) => h.rfqClosed(tx, parseRfqClosed(e)),
};

/** How long shutdown waits for messages in flight before the channel closes. */
export const DRAIN_TIMEOUT_MS = 10_000;

/**
 * Consumes design §5's events, each queue through an IdempotentConsumer: the
 * dedup marker and the conversation changes commit together, and the pushes
 * go out only after that commit.
 */
@Injectable()
export class ConversationEventConsumer
  implements OnModuleInit, BeforeApplicationShutdown
{
  private readonly logger = new Logger(ConversationEventConsumer.name);
  private readonly pending = new AsyncLocalStorage<MessagePush[]>();
  private readonly consumers: Record<RoutingKey, MessageConsumer>;
  private channel?: Channel;
  private consumerTags: string[] = [];
  private inFlight = 0;

  constructor(
    private readonly amqp: AmqpService,
    @Inject(MYSQL_POOL) pool: MysqlPoolLike,
    store: MysqlConversationStore,
    handlers: ConversationEventHandlers,
    @Inject(InMemoryPushBroker)
    private readonly push: Pick<InMemoryPushBroker, 'publish'>,
  ) {
    const transactions = new MysqlTransactionRunner(pool);
    const processedEvents = new MysqlProcessedEventStore();
    this.consumers = Object.fromEntries(
      routingKeys().map((routingKey) => {
        const inner = new IdempotentConsumer<MysqlConnectionLike>({
          consumerName: `conversation.${routingKey}`,
          transactions,
          processedEvents,
          handler: async (envelope, connection) => {
            if (envelope.eventType !== routingKey) {
              throw new NonRetryableError(
                `${envelope.eventId}: ${envelope.eventType} on the ${routingKey} queue`,
              );
            }
            if (envelope.producer !== producerOf(routingKey)) {
              throw new NonRetryableError(
                `${envelope.eventId}: ${routingKey} from ${envelope.producer}`,
              );
            }
            try {
              const pushes = await ROUTES[routingKey](
                handlers,
                store.bind(connection),
                envelope,
              );
              this.pending.getStore()?.push(...pushes);
            } catch (err) {
              if (err instanceof InconsistentEventError) {
                throw new NonRetryableError(err.message);
              }
              throw err;
            }
          },
        });
        return [routingKey, this.afterCommit(inner)];
      }),
    ) as Record<RoutingKey, MessageConsumer>;
  }

  /** The consumer of a routing key (tests feed it messages directly). */
  consumerOf(routingKey: RoutingKey): MessageConsumer {
    return this.consumers[routingKey];
  }

  async onModuleInit(): Promise<void> {
    await this.amqp.onChannelReady((channel) => this.attach(channel));
  }

  private async attach(channel: Channel): Promise<void> {
    this.channel = channel;
    this.consumerTags = [];
    for (const routingKey of routingKeys()) {
      this.consumerTags.push(
        await consumeEvents({
          channel,
          queue: queueName(routingKey),
          consumer: this.consumerOf(routingKey),
          logger: {
            debug: (message) => this.logger.debug(message),
            info: (message) => this.logger.log(message),
            warn: (message, context) =>
              this.logger.warn(`${message} ${JSON.stringify(context ?? {})}`),
            error: (message, context) =>
              this.logger.error(`${message} ${JSON.stringify(context ?? {})}`),
          },
        }),
      );
    }
  }

  /** Stops taking messages and waits a little for those in flight. */
  async beforeApplicationShutdown(): Promise<void> {
    const channel = this.channel;
    for (const tag of this.consumerTags) {
      await channel?.cancel(tag).catch(() => undefined);
    }
    const deadline = Date.now() + DRAIN_TIMEOUT_MS;
    while (this.inFlight > 0 && Date.now() < deadline) {
      await new Promise((resolve) => setTimeout(resolve, 50));
    }
  }

  private afterCommit(inner: MessageConsumer): MessageConsumer {
    return {
      consumerName: inner.consumerName,
      handleMessage: async (body) => {
        this.inFlight += 1;
        const pushes: MessagePush[] = [];
        try {
          const outcome = await this.pending.run(pushes, () =>
            inner.handleMessage(body),
          );
          for (const push of pushes) this.push.publish(push);
          return outcome;
        } finally {
          this.inFlight -= 1;
        }
      },
    };
  }
}
