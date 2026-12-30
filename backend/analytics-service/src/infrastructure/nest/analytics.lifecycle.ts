import { Inject, Injectable, type BeforeApplicationShutdown, type OnApplicationBootstrap } from '@nestjs/common';
import amqp from 'amqplib';
import mysql from 'mysql2/promise';
import {
  AmqpConfirmPublisher,
  DeadLetters,
  MysqlDeadLetterStore,
  MysqlOutboxStore,
  MysqlProcessedEventStore,
  MysqlTransactionRunner,
  OutboxPoller,
  STAFF_ACCOUNT_CHANGED,
  resendDeadLetter,
  startDeadLetterIntake,
  type AmqpChannelLike,
  type AmqpConfirmChannelLike,
  type Logger,
  type MysqlConnectionLike,
} from '@agricontract/eventing';
import type { ProjectionHandler } from '../../application/port';
import { DeleteExpiredEvents } from '../../application/usecase/deleteExpiredEvents';
import { ScanAmlPatterns } from '../../application/usecase/scanAmlPatterns';
import { AmlScanJob } from '../amlScanJob';
import type { Config } from '../config';
import { gracefulShutdown } from '../lifecycle';
import {
  ANALYTICS_EXCHANGE,
  APPROVAL_QUEUES,
  CONSUMED,
  declarePublishTopology,
  queueName,
  type TopologyChannel,
} from '../messaging/topology';
import { MysqlAmlClusterReader, MysqlEventOutbox, MysqlReportedPatternStore } from '../persistence/mysqlAmlPatterns';
import { MysqlIngestedEventStore } from '../persistence/ingestedEventStore';
import { PeriodicJob } from '../periodicJob';
import { startAnalytics, type AnalyticsRuntime } from '../runtime';
import { CONFIG, LOGGER, PROJECTIONS } from './tokens';

const sleep = (ms: number) => new Promise<void>((r) => setTimeout(r, ms));
const message = (err: unknown) => (err instanceof Error ? err.message : String(err));

class StartupAborted extends Error {}

/**
 * Owns the MySQL pool, the RabbitMQ connection and the ingestion runtime. Nest creates it, calls
 * onApplicationBootstrap (which starts the work in the background, so the HTTP server is already
 * listening and /health answers 503 STARTING while dependencies are down) and, on SIGTERM/SIGINT,
 * beforeApplicationShutdown (the graceful shutdown of rules §4B; Nest then closes the HTTP server).
 */
@Injectable()
export class AnalyticsLifecycle implements OnApplicationBootstrap, BeforeApplicationShutdown {
  private ready = false;
  private shuttingDown = false;
  private pool: ReturnType<typeof mysql.createPool> | undefined;
  private connection: Awaited<ReturnType<typeof amqp.connect>> | undefined;
  private channels: Array<{ close(): Promise<void> }> = [];
  private runtime: AnalyticsRuntime | undefined;
  private letters: DeadLetters<MysqlConnectionLike> | undefined;
  private deadLetterIntake: { stop(): Promise<void> } | undefined;
  private poller: OutboxPoller<MysqlConnectionLike> | undefined;
  private amlJob: AmlScanJob | undefined;
  private retentionJob: PeriodicJob | undefined;
  private starting: Promise<void> = Promise.resolve();

  constructor(
    @Inject(CONFIG) private readonly config: Config,
    @Inject(LOGGER) private readonly logger: Logger,
    @Inject(PROJECTIONS) private readonly projections: readonly ProjectionHandler<MysqlConnectionLike>[],
  ) {}

  isReady(): boolean {
    return this.ready;
  }

  /** The MySQL pool once startup has reached MySQL (the report reads use it); undefined before that. */
  queryPool(): ReturnType<typeof mysql.createPool> | undefined {
    return this.ready ? this.pool : undefined;
  }

  /** The dead letters of this service, once it is ready. */
  deadLetters(): DeadLetters<MysqlConnectionLike> | undefined {
    return this.ready ? this.letters : undefined;
  }

  onApplicationBootstrap(): void {
    // Not awaited on purpose: Nest must go on and start listening while dependencies are still down.
    this.starting = this.start().catch((err: unknown) => {
      if (err instanceof StartupAborted) return;
      this.logger.error('analytics-service failed to start', { error: message(err) });
      process.exit(1);
    });
  }

  /** Analytics is non-critical: if a dependency is down at startup, keep retrying instead of crashing. */
  private async withRetry<T>(what: string, fn: () => Promise<T>): Promise<T> {
    for (let attempt = 1; ; attempt += 1) {
      if (this.shuttingDown) throw new StartupAborted();
      try {
        return await fn();
      } catch (err) {
        const wait = Math.min(30_000, 1000 * 2 ** Math.min(attempt, 5));
        this.logger.warn(`${what} unavailable, retrying`, { attempt, waitMs: wait, error: message(err) });
        await sleep(wait);
      }
    }
  }

  private async start(): Promise<void> {
    const { config, logger } = this;
    const pool = mysql.createPool({ ...config.db, connectionLimit: 10, dateStrings: true, timezone: 'Z' });
    this.pool = pool;
    await this.withRetry('MySQL', () => pool.query('SELECT 1'));

    const conn = await this.withRetry('RabbitMQ', () => amqp.connect(config.amqpUrl));
    this.connection = conn;
    conn.on('close', () => {
      if (this.shuttingDown) return;
      // Messages not yet acked stay in the durable queues and are redelivered; dedupe handles repeats.
      logger.error('RabbitMQ connection closed, exiting so the orchestrator restarts the service');
      process.exit(1);
    });
    conn.on('error', (err: Error) => logger.error('RabbitMQ connection error', { error: err.message }));

    const consumeChannel = await conn.createChannel();
    const monitorChannel = await conn.createChannel();
    this.channels = [consumeChannel, monitorChannel];
    for (const channel of [consumeChannel, monitorChannel]) {
      channel.on('error', (err: Error) => logger.error('RabbitMQ channel error', { error: err.message }));
    }
    consumeChannel.on('close', () => {
      if (this.shuttingDown) return;
      logger.error('RabbitMQ consume channel closed, exiting so the orchestrator restarts the service');
      process.exit(1);
    });
    await consumeChannel.prefetch(config.prefetch);
    if (this.shuttingDown) throw new StartupAborted();

    // Publish side (#271): analytics exchange + consumer queues declared ahead, then a confirm channel for the
    // outbox poller. The scan only writes to MySQL; the poller publishes after commit (transactional outbox).
    await declarePublishTopology(consumeChannel as unknown as TopologyChannel);
    const publishChannel = await conn.createConfirmChannel();
    this.channels.push(publishChannel);
    publishChannel.on('error', (err: Error) => logger.error('RabbitMQ channel error', { error: err.message }));
    publishChannel.on('close', () => {
      if (this.shuttingDown) return;
      // Unpublished events stay PENDING in event_outbox and are published after the restart.
      logger.error('RabbitMQ publish channel closed, exiting so the orchestrator restarts the service');
      process.exit(1);
    });
    const transactions = new MysqlTransactionRunner(pool);
    if (this.shuttingDown) throw new StartupAborted();
    const letters = new DeadLetters<MysqlConnectionLike>({
      store: new MysqlDeadLetterStore(),
      transactions,
      send: (letter) => resendDeadLetter(publishChannel as unknown as AmqpConfirmChannelLike, letter),
      approvalQueues: APPROVAL_QUEUES,
      logger,
    });
    this.letters = letters;

    this.runtime = await startAnalytics({
      consumeChannel: consumeChannel as unknown as AmqpChannelLike & TopologyChannel,
      monitorChannel,
      transactions,
      processedEvents: new MysqlProcessedEventStore({ table: 'analytics_idempotency_log' }),
      store: new MysqlIngestedEventStore(),
      projections: this.projections,
      logger,
      dlqMonitorIntervalMs: config.dlqMonitorIntervalMs,
      countWaiting: () => letters.countWaiting(),
    });
    this.deadLetterIntake = await startDeadLetterIntake({
      channel: consumeChannel as unknown as AmqpChannelLike,
      queues: CONSUMED.map((s) => queueName(s.eventType)),
      staffQueue: queueName(STAFF_ACCOUNT_CHANGED),
      letters,
      logger,
    });

    this.poller = new OutboxPoller({
      store: new MysqlOutboxStore(),
      transactions,
      publisher: new AmqpConfirmPublisher(publishChannel as unknown as AmqpConfirmChannelLike),
      exchange: ANALYTICS_EXCHANGE,
      pollIntervalMs: config.outboxPollIntervalMs,
      logger,
    });
    this.poller.start();
    if (config.amlScan.enabled) {
      const scan = new ScanAmlPatterns<MysqlConnectionLike>({
        transactions,
        clusters: new MysqlAmlClusterReader(),
        reported: new MysqlReportedPatternStore(),
        outbox: new MysqlEventOutbox(),
      });
      this.amlJob = new AmlScanJob(scan, { intervalMs: config.amlScan.intervalMs, logger });
      this.amlJob.start();
    } else {
      logger.info('AML pattern scan disabled by configuration');
    }
    const retention = new DeleteExpiredEvents<MysqlConnectionLike>({
      transactions,
      events: new MysqlIngestedEventStore(),
      retentionYears: config.eventRetention.years,
    });
    this.retentionJob = new PeriodicJob(
      'Raw event retention',
      async (now) => {
        const { receivedBefore, deleted } = await retention.run(now);
        return { receivedBefore: receivedBefore.toISOString(), deleted };
      },
      { intervalMs: config.eventRetention.intervalMs, logger },
    );
    this.retentionJob.start();
    this.ready = !this.shuttingDown;
    logger.info('analytics-service ready', { projections: this.projections.map((p) => p.eventType) });
  }

  async beforeApplicationShutdown(signal?: string): Promise<void> {
    if (this.shuttingDown) return;
    this.shuttingDown = true;
    this.logger.info('Signal received, shutting down', { signal });
    const result = await gracefulShutdown(
      {
        markNotReady: () => {
          this.ready = false;
        },
        stopMonitor: () => this.runtime?.stopMonitor(),
        // Nest closes the HTTP server right after this hook, once consumption has stopped.
        stopHttp: async () => {},
        stopConsuming: async () => {
          await this.runtime?.stopConsuming();
          await this.deadLetterIntake?.stop();
        },
        stopBackgroundWork: async () => {
          await this.amlJob?.stop();
          await this.retentionJob?.stop();
          await this.poller?.stop();
        },
        awaitIdle: async (ms) => (this.runtime ? this.runtime.awaitIdle(ms) : true),
        closeDatabase: async () => {
          await this.pool?.end();
        },
        closeBroker: async () => {
          for (const channel of this.channels) await channel.close().catch(() => {});
          await this.connection?.close();
        },
      },
      { logger: this.logger, timeoutMs: this.config.shutdownTimeoutMs },
    );
    await this.starting;
    if (result !== 'CLEAN') process.exitCode = 1;
  }
}
