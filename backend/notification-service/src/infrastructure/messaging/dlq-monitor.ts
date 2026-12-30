import { Injectable, Logger } from '@nestjs/common';
import { Interval } from '@nestjs/schedule';
import { describeError } from '../describe-error';
import { AmqpService } from './amqp.provider';
import { DeadLetterIntake } from './dead-letter.intake';
import { dlqNames } from './topology';

/** Every 5 minutes, as the Java DlqMonitor (fixedDelay = 300000). */
export const DLQ_CHECK_INTERVAL_MS = 300_000;

/**
 * Warns while dead letters wait for staff (fix the cause, then replay or park
 * them), and while a DLQ holds messages that could not be stored.
 */
@Injectable()
export class DlqMonitor {
  private readonly logger = new Logger(DlqMonitor.name);

  constructor(
    private readonly amqp: AmqpService,
    private readonly deadLetters: DeadLetterIntake,
  ) {}

  @Interval(DLQ_CHECK_INTERVAL_MS)
  async checkDlqDepth(): Promise<void> {
    try {
      const waiting = await this.deadLetters.letters.countWaiting();
      if (waiting > 0) {
        this.logger.warn(`${waiting} dead letter(s) wait for replay or park`);
      }
    } catch (err) {
      this.logger.warn(`Dead letter count failed: ${describeError(err)}`);
    }
    if (!this.amqp.isHealthy()) {
      this.logger.warn('DLQ check skipped: RabbitMQ channel is not ready');
      return;
    }
    const channel = this.amqp.getChannel();
    for (const dlq of dlqNames()) {
      try {
        const { messageCount } = await channel.checkQueue(dlq);
        if (messageCount > 0) {
          this.logger.warn(
            `DLQ ${dlq} has ${messageCount} message(s) — not stored in dead_letter`,
          );
        }
      } catch (err) {
        this.logger.warn(`DLQ check of ${dlq} failed: ${describeError(err)}`);
        return; // the channel may be gone; try again next interval
      }
    }
  }
}
