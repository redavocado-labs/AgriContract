import { Inject, Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import {
  CLOCK,
  CONVERSATION_STORE,
  type Clock,
  type ConversationStore,
} from '../../application/ports';
import { describeError } from '../describe-error';

/** Far longer than contract.created is late, even when it is replayed from its DLQ. */
const RETENTION_MS = 30 * 24 * 60 * 60 * 1000;

/**
 * Drops the lifecycle events parked for contracts that never get a chat: created
 * without organization ids (#980), or before this service ran.
 */
@Injectable()
export class ParkedEventPurgeJob {
  private readonly logger = new Logger(ParkedEventPurgeJob.name);

  constructor(
    @Inject(CONVERSATION_STORE) private readonly store: ConversationStore,
    @Inject(CLOCK) private readonly clock: Clock,
  ) {}

  @Cron(CronExpression.EVERY_DAY_AT_3AM)
  async run(): Promise<void> {
    const before = new Date(this.clock.now().getTime() - RETENTION_MS);
    try {
      const purged = await this.store.inTransaction((tx) =>
        tx.purgeParkedContractEvents(before),
      );
      if (purged > 0) {
        this.logger.log(`Purged ${purged} parked contract event(s)`);
      }
    } catch (err) {
      this.logger.error(
        `Purging parked contract events failed: ${describeError(err)}`,
      );
    }
  }
}
