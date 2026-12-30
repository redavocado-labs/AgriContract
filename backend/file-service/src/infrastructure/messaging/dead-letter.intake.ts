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
} from '@agricontract/eventing';
import type { Pool } from 'mysql2/promise';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { AmqpService } from './amqp.service';
import { eventingLogger } from './eventing-logger';
import { VIRUS_SCAN_QUEUE } from './topology';

/** Dead letters held at once; each is a small scan job. */
const PREFETCH = 10;

/**
 * Moves the messages of file-service.virus-scan.dlq into `dead_letter` and
 * sends them again when staff ask for it; the rules are @agricontract/eventing's.
 */
@Injectable()
export class DeadLetterIntake
  implements OnModuleInit, BeforeApplicationShutdown
{
  readonly letters: DeadLetters<MysqlConnectionLike>;
  private readonly logger = eventingLogger(DeadLetterIntake.name);
  private intake?: { stop(): Promise<void> };

  constructor(
    @Inject(MYSQL_POOL) pool: Pool,
    private readonly amqp: AmqpService,
  ) {
    this.letters = new DeadLetters({
      store: new MysqlDeadLetterStore(),
      transactions: new MysqlTransactionRunner(pool),
      send: async (letter) => {
        const channels = amqp.channels();
        if (!channels) throw new Error('RabbitMQ is not connected');
        await resendDeadLetter(channels.publish, letter);
      },
      // A scan job is none of the approval events of data-governance design §8b.1.
      approvalQueues: [],
      logger: this.logger,
    });
  }

  async onModuleInit(): Promise<void> {
    // On the publish channel: the consume channel's prefetch is the scan worker's.
    await this.amqp.onChannelsReady(async ({ publish }) => {
      await publish.prefetch(PREFETCH);
      this.intake = await startDeadLetterIntake({
        channel: publish,
        queues: [VIRUS_SCAN_QUEUE],
        letters: this.letters,
        logger: this.logger,
      });
    });
  }

  /** Before AmqpService closes the channels and MysqlService the pool. */
  async beforeApplicationShutdown(): Promise<void> {
    await this.intake?.stop();
  }
}
