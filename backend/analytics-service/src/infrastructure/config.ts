export interface Config {
  port: number;
  db: { host: string; port: number; database: string; user: string; password: string };
  amqpUrl: string;
  prefetch: number;
  /** How often the dead-letter queues are checked for stuck events. */
  dlqMonitorIntervalMs: number;
  /** Time given to in-flight deliveries on SIGTERM/SIGINT (keep below the orchestrator's kill grace period). */
  shutdownTimeoutMs: number;
  /**
   * X-Gateway-Secret the API gateway sends with every routed request. Empty means not configured: every
   * report request is then refused (403), never served unauthenticated.
   */
  gatewaySecret: string;
  /** AmlPatternScanJob (design §3.5): runs at start-up, then every intervalMs; never on the transaction path. */
  amlScan: { enabled: boolean; intervalMs: number };
  /** Raw events are deleted this many years after ingestion (data-governance §8), checked every intervalMs. */
  eventRetention: { years: number; intervalMs: number };
  /** How often the outbox poller publishes committed events (analytics.structuring_pattern_detected). */
  outboxPollIntervalMs: number;
}

/** A typo here would delete events that must stay, so anything but a whole number of years stops the start-up. */
function retentionYears(value = '2'): number {
  if (!/^[1-9]\d?$/.test(value)) throw new Error(`EVENT_RETENTION_YEARS must be 1 to 99, got "${value}"`);
  return Number(value);
}

/** Same environment variable names as the other services / docker-compose. */
export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const user = env.RABBITMQ_USERNAME ?? 'guest';
  const pass = env.RABBITMQ_PASSWORD ?? 'guest';
  const host = env.RABBITMQ_HOST ?? 'localhost';
  const port = env.RABBITMQ_PORT ?? '5672';
  return {
    port: Number(env.SERVER_PORT ?? 8093),
    db: {
      host: env.DB_HOST ?? 'localhost',
      port: Number(env.DB_PORT ?? 3306),
      database: env.DB_NAME ?? 'analytics_db',
      user: env.DB_USERNAME ?? 'root',
      password: env.DB_PASSWORD ?? '',
    },
    amqpUrl: env.AMQP_URL ?? `amqp://${encodeURIComponent(user)}:${encodeURIComponent(pass)}@${host}:${port}`,
    // Bounded in-flight messages per consumer: the backlog drains steadily after an outage
    // instead of flooding the DB with every buffered message at once.
    prefetch: Number(env.ANALYTICS_PREFETCH ?? 20),
    dlqMonitorIntervalMs: Number(env.DLQ_MONITOR_INTERVAL_MS ?? 30_000),
    shutdownTimeoutMs: Number(env.SHUTDOWN_TIMEOUT_MS ?? 25_000),
    gatewaySecret: env.GATEWAY_INTERNAL_SECRET ?? '',
    amlScan: {
      enabled: env.AML_SCAN_ENABLED !== 'false',
      intervalMs: Number(env.AML_SCAN_INTERVAL_MS ?? 24 * 60 * 60 * 1000),
    },
    eventRetention: {
      years: retentionYears(env.EVENT_RETENTION_YEARS),
      intervalMs: Number(env.EVENT_RETENTION_INTERVAL_MS ?? 24 * 60 * 60 * 1000),
    },
    outboxPollIntervalMs: Number(env.OUTBOX_POLL_INTERVAL_MS ?? 1000),
  };
}
