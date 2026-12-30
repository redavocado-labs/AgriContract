import {
  Inject,
  Injectable,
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
  type MysqlPoolLike,
} from '@agricontract/eventing';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { AmqpService } from './amqp.provider';
import { eventingLogger } from './eventing-logger';
import { STAFF_ACCOUNT_QUEUE, consumedQueues, queueName } from './topology';

/** Queues whose replay an OPERATOR proposes and an ADMIN approves (data-governance design §8b.1). */
export const APPROVAL_QUEUES: readonly string[] = [
  queueName('contract.terminated'),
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
  private readonly logger = eventingLogger(DeadLetterIntake.name);
  private intake?: { stop(): Promise<void> };

  constructor(
    @Inject(MYSQL_POOL) pool: MysqlPoolLike,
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
