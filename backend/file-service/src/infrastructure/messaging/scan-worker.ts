import {
  Inject,
  Injectable,
  type BeforeApplicationShutdown,
  type OnModuleInit,
} from '@nestjs/common';
import {
  consumeEvents,
  type MessageConsumer,
  type OutboxPoller,
} from '@agricontract/eventing';
import { AmqpService } from './amqp.service';
import { ConfirmChannelPublisher } from './confirm-channel-publisher';
import { eventingLogger } from './eventing-logger';
import { VIRUS_SCAN_QUEUE } from './topology';

/** Scans in flight per instance: each holds a storage read and a clamd connection. */
export const SCAN_PREFETCH = 2;

/**
 * §4 retry: 3 attempts in all, 5 s then 10 s apart, then the DLQ. Long
 * enough for a storage or clamd hiccup, short enough not to hold the queue.
 */
export const SCAN_RETRY = {
  maxAttempts: 3,
  initialBackoffMs: 5_000,
  maxBackoffMs: 10_000,
} as const;

/** Injection token of the outbox poller that publishes to agricontract.files. */
export const FILES_OUTBOX_POLLER = Symbol('FILES_OUTBOX_POLLER');
/** Injection token of the consumer of file-service.virus-scan. */
export const VIRUS_SCAN_CONSUMER = Symbol('VIRUS_SCAN_CONSUMER');

/**
 * Runs the asynchronous side of file-service (built in VirusScanModule):
 *
 * - the outbox poller, which publishes committed event_outbox rows to
 *   agricontract.files with publisher confirms (at least once, same eventId on
 *   a repeat) — the scan jobs and file.ready / file.failed;
 * - VirusScanConsumer on file-service.virus-scan, started on every
 *   (re)connect.
 *
 * Shutdown (before the pool and the connection close): the consumer is
 * cancelled, then the poller finishes its batch. A scan cut short is not
 * acked, so the broker redelivers it and the scan runs again.
 */
@Injectable()
export class ScanWorker implements OnModuleInit, BeforeApplicationShutdown {
  private consumerTag?: string;
  private stopped = false;

  constructor(
    private readonly amqp: AmqpService,
    private readonly publisher: ConfirmChannelPublisher,
    @Inject(FILES_OUTBOX_POLLER) private readonly poller: OutboxPoller<unknown>,
    @Inject(VIRUS_SCAN_CONSUMER) private readonly consumer: MessageConsumer,
  ) {}

  async onModuleInit(): Promise<void> {
    await this.amqp.onChannelsReady(async ({ consume, publish }) => {
      if (this.stopped) return;
      this.publisher.use(publish);
      // From the first connection on (start is idempotent): rows written
      // before it simply wait, instead of failing a publish every second.
      this.poller.start();
      await consume.prefetch(SCAN_PREFETCH);
      this.consumerTag = await consumeEvents({
        channel: consume,
        queue: VIRUS_SCAN_QUEUE,
        consumer: this.consumer,
        ...SCAN_RETRY,
        logger: eventingLogger('VirusScan'),
      });
    });
  }

  async beforeApplicationShutdown(): Promise<void> {
    this.stopped = true;
    const channel = this.amqp.channels()?.consume;
    if (channel && this.consumerTag) {
      await channel.cancel(this.consumerTag).catch(() => undefined);
    }
    await this.poller.stop();
  }
}
