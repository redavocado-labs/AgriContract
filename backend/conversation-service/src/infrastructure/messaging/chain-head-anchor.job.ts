import { Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { AnchorChainHeads } from '../../application/anchor-chain-heads';
import { describeError } from '../describe-error';

/** Runs the hourly anchoring of CONTRACT conversations (design §2.4, D151). */
@Injectable()
export class ChainHeadAnchorJob {
  private readonly logger = new Logger(ChainHeadAnchorJob.name);
  private running = false;

  constructor(private readonly anchor: AnchorChainHeads) {}

  @Cron(CronExpression.EVERY_HOUR)
  async run(): Promise<void> {
    if (this.running) return;
    this.running = true;
    try {
      const recorded = await this.anchor.run();
      if (recorded > 0) this.logger.log(`Anchored ${recorded} chain head(s)`);
    } catch (err) {
      // Nothing is lost: the next hour anchors from the same unanchored sequence.
      this.logger.error(`Chain head anchoring failed: ${describeError(err)}`);
    } finally {
      this.running = false;
    }
  }
}
