import { Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { PurgeParkedEvents } from '../../application/purge-parked-events';
import { describeError } from '../describe-error';

/** Runs the daily purge of parked contract events (#985). */
@Injectable()
export class ParkedEventPurgeJob {
  private readonly logger = new Logger(ParkedEventPurgeJob.name);

  constructor(private readonly purge: PurgeParkedEvents) {}

  @Cron(CronExpression.EVERY_DAY_AT_3AM)
  async run(): Promise<void> {
    try {
      const purged = await this.purge.run();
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
