import {
  Inject,
  Injectable,
  Logger,
  type BeforeApplicationShutdown,
  type OnModuleInit,
} from '@nestjs/common';
import {
  DeadLetters,
  MysqlDeadLetterStore,
  MysqlTransactionRunner,
  resendDeadLetter,
  startDeadLetterIntake,
  type MysqlConnectionLike,
} from '@agricontract/eventing';
import type { Pool } from 'mysql2/promise';
import { eventingLogger } from '../logging/eventing-logger';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { AmqpService } from './amqp.provider';
import {
  STAFF_ACCOUNT_QUEUE,
  consumedQueues,
  queueName,
  type RoutingKey,
} from './topology';

/** Anchors, key and lock notices, audit and reconciliation alerts (data-governance design §8b.1). */
const APPROVAL_KEYS: readonly RoutingKey[] = [
  'notification.contract_anchor_requested',
  'notification.milestone_anchor_requested',
  'notification.verifier_key_anchor_requested',
  'notification.security_lock_changed_requested',
  'notification.audit_digest_requested',
  'notification.audit_failure_requested',
  'notification.reconciliation_mismatch_requested',
];

/** Queues whose replay an OPERATOR proposes and an ADMIN approves. */
export const APPROVAL_QUEUES: readonly string[] = [
  ...APPROVAL_KEYS.map(queueName),
  STAFF_ACCOUNT_QUEUE,
];

/**
 * Moves the messages of this service's DLQs into `dead_letter` and sends them
 * again when staff ask for it; the rules are @agricontract/eventing's.
 */
@Injectable()
export class DeadLetterIntake
  implements OnModuleInit, BeforeApplicationShutdown
{
  readonly letters: DeadLetters<MysqlConnectionLike>;
  private readonly logger = eventingLogger(new Logger(DeadLetterIntake.name));
  private intake?: { stop(): Promise<void> };

  constructor(
    @Inject(MYSQL_POOL) pool: Pool,
    private readonly amqp: AmqpService,
  ) {
    this.letters = new DeadLetters({
      store: new MysqlDeadLetterStore(),
      transactions: new MysqlTransactionRunner(pool),
      send: async (letter) => resendDeadLetter(amqp.getChannel(), letter),
      approvalQueues: APPROVAL_QUEUES,
      logger: this.logger,
    });
  }

  async onModuleInit(): Promise<void> {
    await this.amqp.onChannelReady(async (channel) => {
      this.intake = await startDeadLetterIntake({
        channel,
        queues: consumedQueues(),
        staffQueue: STAFF_ACCOUNT_QUEUE,
        letters: this.letters,
        logger: this.logger,
      });
    });
  }

  /** Before AmqpService closes the channel and MysqlService the pool. */
  async beforeApplicationShutdown(): Promise<void> {
    await this.intake?.stop();
  }
}
