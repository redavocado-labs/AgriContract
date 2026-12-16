import {
  Inject,
  Injectable,
  Logger,
  type OnApplicationBootstrap,
  type OnApplicationShutdown,
} from '@nestjs/common';
import {
  MysqlOutboxStore,
  MysqlTransactionRunner,
  OutboxPoller,
} from '@agricontract/eventing';
import type { Pool } from 'mysql2/promise';
import { MYSQL_POOL } from '../persistence/mysql.provider';
import { AmqpService } from './amqp.provider';
import { CONVERSATION_EXCHANGE } from './chain-head-envelope';

/**
 * Publishes event_outbox on agricontract.conversation after commit, with
 * publisher confirms. A row written while RabbitMQ is down waits.
 */
@Injectable()
export class OutboxRelay
  implements OnApplicationBootstrap, OnApplicationShutdown
{
  private readonly poller: OutboxPoller<unknown>;

  constructor(@Inject(MYSQL_POOL) pool: Pool, amqp: AmqpService) {
    const logger = new Logger('Outbox');
    this.poller = new OutboxPoller({
      store: new MysqlOutboxStore(),
      transactions: new MysqlTransactionRunner(pool),
      publisher: amqp,
      exchange: CONVERSATION_EXCHANGE,
      logger: {
        debug: (m) => logger.debug(m),
        info: (m) => logger.log(m),
        warn: (m, meta) =>
          logger.warn(meta ? `${m} ${JSON.stringify(meta)}` : m),
        error: (m, meta) =>
          logger.error(meta ? `${m} ${JSON.stringify(meta)}` : m),
      },
    });
  }

  onApplicationBootstrap(): void {
    this.poller.start();
  }

  async onApplicationShutdown(): Promise<void> {
    await this.poller.stop();
  }
}
