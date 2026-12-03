import { randomUUID } from 'node:crypto';
import type { Server } from 'node:http';
import {
  Inject,
  Injectable,
  Module,
  type BeforeApplicationShutdown,
  type OnApplicationBootstrap,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { HttpAdapterHost } from '@nestjs/core';
import { ConversationUseCases } from './application/conversation.use-cases';
import { ConversationEventHandlers } from './application/event-handlers';
import {
  CLOCK,
  CONVERSATION_STORE,
  DISPUTE_STATUS_PORT,
  ID_GENERATOR,
  MEMBERSHIP_PORT,
  PUSH_PORT,
  RFQ_SUMMARY_PORT,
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
import {
  DisputeStatusClient,
  RfqSummaryClient,
} from './infrastructure/clients/dispute-status.client';
import { MembershipClient } from './infrastructure/clients/membership.client';
import {
  AdminConversationsController,
  ConversationsController,
} from './infrastructure/http/conversations.controller';
import { ConversationEventConsumer } from './infrastructure/messaging/conversation-event.consumer';
import { DlqMonitor } from './infrastructure/messaging/dlq-monitor';
import { MessagingModule } from './infrastructure/messaging/messaging.module';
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
  controllers: [ConversationsController, AdminConversationsController],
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
    InMemoryPushBroker,
    { provide: PUSH_PORT, useExisting: InMemoryPushBroker },
    {
      provide: ConversationUseCases,
      inject: [
        CONVERSATION_STORE,
        MEMBERSHIP_PORT,
        RFQ_SUMMARY_PORT,
        PUSH_PORT,
        CLOCK,
        ID_GENERATOR,
      ],
      useFactory: (
        store: ConversationStore,
        memberships: MembershipPort,
        summaries: RfqSummaryPort,
        push: PushPort,
        clock: Clock,
        ids: IdGenerator,
      ) =>
        new ConversationUseCases(
          store,
          memberships,
          summaries,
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
        new ConversationEventHandlers(clock, ids),
    },
    ConversationEventConsumer,
    DlqMonitor,
    {
      provide: ConversationSocketServer,
      inject: [InMemoryPushBroker, MEMBERSHIP_PORT, CLOCK, ConfigService],
      useFactory: (
        broker: InMemoryPushBroker,
        memberships: MembershipPort,
        clock: Clock,
        config: Config,
      ) =>
        new ConversationSocketServer(
          broker,
          memberships,
          clock,
          config.get('gatewaySecret', { infer: true }),
        ),
    },
    SocketLifecycle,
  ],
})
export class ConversationModule {}
