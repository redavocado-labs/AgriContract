import { randomUUID } from 'node:crypto';
import type { Server } from 'node:http';
import {
  Inject,
  Injectable,
  Logger,
  Module,
  type BeforeApplicationShutdown,
  type OnApplicationBootstrap,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { HttpAdapterHost } from '@nestjs/core';
import { AnchorChainHeads } from './application/anchor-chain-heads';
import { ConversationUseCases } from './application/conversation.use-cases';
import { ConversationEventHandlers } from './application/event-handlers';
import { PurgeParkedEvents } from './application/purge-parked-events';
import {
  CLOCK,
  CONVERSATION_STORE,
  DISPUTE_STATUS_PORT,
  ID_GENERATOR,
  MEMBERSHIP_PORT,
  PUSH_PORT,
  RFQ_SUMMARY_PORT,
  LISTING_OWNER_PORT,
  type ListingOwnerPort,
  type Clock,
  type ConversationStore,
  type DisputeStatusPort,
  type IdGenerator,
  type MembershipPort,
  type PushPort,
  type RfqSummaryPort,
} from './application/ports';
import { StaffUseCases } from './application/staff.use-cases';
import type { AppConfig } from './config/env.validation';
import { DisputeStatusClient } from './infrastructure/clients/dispute-status.client';
import { ListingOwnerClient } from './infrastructure/clients/listing-owner.client';
import { RfqSummaryClient } from './infrastructure/clients/rfq-summary.client';
import { MembershipClient } from './infrastructure/clients/membership.client';
import {
  AdminConversationsController,
  ConversationsController,
} from './infrastructure/http/conversations.controller';
import { DeadLettersController } from './infrastructure/http/dead-letters.controller';
import { ConversationEventConsumer } from './infrastructure/messaging/conversation-event.consumer';
import { DeadLetterIntake } from './infrastructure/messaging/dead-letter.intake';
import { DlqMonitor } from './infrastructure/messaging/dlq-monitor';
import { ChainHeadAnchorJob } from './infrastructure/messaging/chain-head-anchor.job';
import { MessagingModule } from './infrastructure/messaging/messaging.module';
import { OutboxRelay } from './infrastructure/messaging/outbox-relay';
import { ParkedEventPurgeJob } from './infrastructure/messaging/parked-event-purge.job';
import { MysqlConversationStore } from './infrastructure/persistence/mysql-conversation.store';
import { PersistenceModule } from './infrastructure/persistence/persistence.module';
import { ConversationSocketServer } from './infrastructure/push/conversation-socket.server';
import { InMemoryPushBroker } from './infrastructure/push/push-broker';

type Config = ConfigService<AppConfig, true>;

const http = (config: Config, baseUrl: string) => ({
  baseUrl,
  secret: config.get('serviceInternalSecret', { infer: true }),
});

/** Attaches the push websocket to the HTTP server, and closes it first on shutdown. */
@Injectable()
export class SocketLifecycle
  implements OnApplicationBootstrap, BeforeApplicationShutdown
{
  constructor(
    private readonly adapter: HttpAdapterHost,
    @Inject(ConversationSocketServer)
    private readonly sockets: ConversationSocketServer,
  ) {}

  onApplicationBootstrap(): void {
    this.sockets.attach(this.adapter.httpAdapter.getHttpServer() as Server);
  }

  beforeApplicationShutdown(): void {
    this.sockets.close();
  }
}

@Module({
  imports: [PersistenceModule, MessagingModule],
  controllers: [
    ConversationsController,
    AdminConversationsController,
    DeadLettersController,
  ],
  providers: [
    MysqlConversationStore,
    { provide: CONVERSATION_STORE, useExisting: MysqlConversationStore },
    { provide: CLOCK, useValue: { now: () => new Date() } satisfies Clock },
    {
      provide: ID_GENERATOR,
      useValue: { newId: () => randomUUID() } satisfies IdGenerator,
    },
    {
      provide: MEMBERSHIP_PORT,
      inject: [ConfigService],
      useFactory: (config: Config): MembershipPort =>
        new MembershipClient(
          http(config, config.get('userServiceUrl', { infer: true })),
          config.get('membershipCacheMs', { infer: true }),
        ),
    },
    {
      provide: DISPUTE_STATUS_PORT,
      inject: [ConfigService],
      useFactory: (config: Config): DisputeStatusPort =>
        new DisputeStatusClient(
          http(config, config.get('contractServiceUrl', { infer: true })),
        ),
    },
    {
      provide: RFQ_SUMMARY_PORT,
      inject: [ConfigService],
      useFactory: (config: Config): RfqSummaryPort => {
        const url = config.get('rfqServiceUrl', { infer: true });
        return new RfqSummaryClient(url === null ? null : http(config, url));
      },
    },
    {
      provide: LISTING_OWNER_PORT,
      inject: [ConfigService],
      useFactory: (config: Config): ListingOwnerPort =>
        new ListingOwnerClient(
          http(config, config.get('productServiceUrl', { infer: true })),
        ),
    },
    InMemoryPushBroker,
    { provide: PUSH_PORT, useExisting: InMemoryPushBroker },
    {
      provide: ConversationUseCases,
      inject: [
        CONVERSATION_STORE,
        MEMBERSHIP_PORT,
        RFQ_SUMMARY_PORT,
        LISTING_OWNER_PORT,
        PUSH_PORT,
        CLOCK,
        ID_GENERATOR,
      ],
      useFactory: (
        store: ConversationStore,
        memberships: MembershipPort,
        summaries: RfqSummaryPort,
        listings: ListingOwnerPort,
        push: PushPort,
        clock: Clock,
        ids: IdGenerator,
      ) =>
        new ConversationUseCases(
          store,
          memberships,
          summaries,
          listings,
          push,
          clock,
          ids,
        ),
    },
    {
      provide: StaffUseCases,
      inject: [CONVERSATION_STORE, DISPUTE_STATUS_PORT, CLOCK],
      useFactory: (
        store: ConversationStore,
        disputes: DisputeStatusPort,
        clock: Clock,
      ) => new StaffUseCases(store, disputes, clock),
    },
    {
      provide: ConversationEventHandlers,
      inject: [CLOCK, ID_GENERATOR],
      useFactory: (clock: Clock, ids: IdGenerator) =>
        new ConversationEventHandlers(
          clock,
          ids,
          new Logger(ConversationEventHandlers.name),
        ),
    },
    {
      provide: AnchorChainHeads,
      inject: [CONVERSATION_STORE, CLOCK],
      useFactory: (store: ConversationStore, clock: Clock) =>
        new AnchorChainHeads(store, clock),
    },
    ChainHeadAnchorJob,
    {
      provide: PurgeParkedEvents,
      inject: [CONVERSATION_STORE, CLOCK],
      useFactory: (store: ConversationStore, clock: Clock) =>
        new PurgeParkedEvents(store, clock),
    },
    ParkedEventPurgeJob,
    OutboxRelay,
    ConversationEventConsumer,
    DeadLetterIntake,
    DlqMonitor,
    {
      provide: ConversationSocketServer,
      inject: [InMemoryPushBroker, ConversationUseCases, ConfigService],
      useFactory: (
        broker: InMemoryPushBroker,
        conversations: ConversationUseCases,
        config: Config,
      ) =>
        new ConversationSocketServer(
          broker,
          conversations,
          config.get('gatewaySecret', { infer: true }),
        ),
    },
    SocketLifecycle,
  ],
})
export class ConversationModule {}
