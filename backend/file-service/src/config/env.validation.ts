/**
 * Environment of file-service. Defaults match the compose services (file-db on
 * 3317, object-storage on 8333 with the dev identity of
 * infra/seaweedfs/s3.json), so a local run needs no variable. Inject as
 * `ConfigService<AppConfig, true>` and read with `config.get('db', { infer: true })`.
 */
export interface AppConfig {
  db: {
    host: string;
    port: number;
    name: string;
    username: string;
    password: string;
  };
  /** S3-compatible object storage (file-service-phase2-design.md §2.3). */
  storage: {
    endpoint: string;
    region: string;
    bucket: string;
    accessKeyId: string;
    secretAccessKey: string;
  };
  serverPort: number;
  /**
   * X-Internal-Secret of service-to-service calls (supplementary-services-api.yaml
   * storeOnBehalfOf), the same SERVICE_INTERNAL_SECRET as the other services.
   */
  serviceInternalSecret: string;
  /** X-Gateway-Secret the API gateway sends on /api/v1 routes (GATEWAY_INTERNAL_SECRET). */
  gatewayInternalSecret: string;
  /** Broker of the outbox (file.uploaded.direct, file.ready, file.failed) and the scan queue. */
  rabbitmq: {
    host: string;
    port: number;
    username: string;
    password: string;
  };
  /** clamd of the virus scan (compose `clamav`, host port 3410). */
  clamav: {
    host: string;
    port: number;
  };
  /** Period of the check that warns while file-service.virus-scan.dlq holds messages; 0 = off. */
  dlqCheckIntervalMs: number;
  /** Period of the lifecycle job (orphans, expiry, pending and stray blobs, #276); 0 = off. */
  lifecycleIntervalMs: number;
  /**
   * The address mails are sent to; email_intake_failure.source_mailbox. Also set with the intake off: a scan job left
   * from when it was on still needs it (#1099).
   */
  intakeAddress: string;
  /**
   * The email intake bridge (#275): the `intake@...` IMAP mailbox. null =
   * off, which is the default: it is on only when INTAKE_IMAP_HOST is set
   * (compose sets it to its GreenMail). Then INTAKE_IMAP_USERNAME and
   * INTAKE_IMAP_PASSWORD are required: no secret has a default.
   */
  intake: {
    host: string;
    port: number;
    secure: boolean;
    username: string;
    password: string;
    mailbox: string;
    /** intakeAddress. */
    address: string;
    pollIntervalMs: number;
    /**
     * The authserv-id our receiving mail server writes in its
     * Authentication-Results header (RFC 8601 §2.5). Only headers carrying
     * it are read; null = no trusted receiver, so spfDkimResult is NONE.
     */
    authservId: string | null;
  } | null;
}

/**
 * `ConfigModule.forRoot({ validate })` hook. A missing variable takes its
 * default, except the two internal secrets, which have none; an empty value, a
 * port outside 1–65535, an endpoint that is not an http(s) URL or an invalid
 * bucket name is an error. All errors are reported together and startup fails.
 */
export function validate(env: Record<string, unknown>): AppConfig {
  const errors: string[] = [];

  const text = (name: string, fallback: string): string => {
    const value = env[name];
    if (value === undefined) return fallback;
    if (typeof value !== 'string' || value.trim() === '') {
      errors.push(`${name} must not be empty`);
      return fallback;
    }
    return value;
  };

  /** A value with no default: missing or empty is an error (no secret defaults, #534). */
  const required = (name: string): string => {
    const value = env[name];
    if (typeof value !== 'string' || value.trim() === '') {
      errors.push(`${name} must be set`);
      return '';
    }
    return value;
  };

  const port = (name: string, fallback: number): number => {
    const value = env[name];
    if (value === undefined) return fallback;
    const raw =
      typeof value === 'string' ? value.trim() : JSON.stringify(value);
    const parsed = Number(raw);
    if (!/^\d+$/.test(raw) || parsed < 1 || parsed > 65535) {
      errors.push(`${name} must be an integer from 1 to 65535, got "${raw}"`);
      return fallback;
    }
    return parsed;
  };

  /** Whole milliseconds, 0 included; at most 24 h. */
  const millis = (name: string, fallback: number): number => {
    const value = env[name];
    if (value === undefined) return fallback;
    const raw =
      typeof value === 'string' ? value.trim() : JSON.stringify(value);
    const parsed = Number(raw);
    if (!/^\d+$/.test(raw) || parsed > 86_400_000) {
      errors.push(
        `${name} must be whole milliseconds from 0 to 86400000, got "${raw}"`,
      );
      return fallback;
    }
    return parsed;
  };

  const flag = (name: string, fallback: boolean): boolean => {
    const value = env[name];
    if (value === undefined) return fallback;
    const raw = (typeof value === 'string' ? value : JSON.stringify(value))
      .trim()
      .toLowerCase();
    if (raw !== 'true' && raw !== 'false') {
      errors.push(`${name} must be true or false, got "${raw}"`);
      return fallback;
    }
    return raw === 'true';
  };

  const endpoint = text('S3_ENDPOINT', 'http://localhost:8333');
  if (!/^https?:\/\/[^\s/]+(:\d+)?\/?$/.test(endpoint)) {
    errors.push(
      `S3_ENDPOINT must be an http(s) URL without a path, got "${endpoint}"`,
    );
  }
  const bucket = text('S3_BUCKET', 'agricontract-files');
  // S3 bucket naming rules, the subset every S3-compatible store accepts.
  if (!/^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$/.test(bucket)) {
    errors.push(
      `S3_BUCKET must be 3-63 lower-case letters, digits or hyphens, got "${bucket}"`,
    );
  }

  const intakeAddress = text('INTAKE_ADDRESS', 'intake@agricontract.local');

  const config: AppConfig = {
    db: {
      host: text('DB_HOST', 'localhost'),
      port: port('DB_PORT', 3317),
      name: text('DB_NAME', 'file_db'),
      username: text('DB_USERNAME', 'root'),
      password: text('DB_PASSWORD', 'password'),
    },
    storage: {
      endpoint,
      region: text('S3_REGION', 'us-east-1'),
      bucket,
      accessKeyId: text('S3_ACCESS_KEY', 'agricontract'),
      secretAccessKey: text('S3_SECRET_KEY', 'agricontract-dev-secret'),
    },
    serverPort: port('SERVER_PORT', 8089),
    serviceInternalSecret: required('SERVICE_INTERNAL_SECRET'),
    gatewayInternalSecret: required('GATEWAY_INTERNAL_SECRET'),
    rabbitmq: {
      host: text('RABBITMQ_HOST', 'localhost'),
      port: port('RABBITMQ_PORT', 5672),
      username: text('RABBITMQ_USERNAME', 'guest'),
      password: text('RABBITMQ_PASSWORD', 'guest'),
    },
    clamav: {
      host: text('CLAMAV_HOST', 'localhost'),
      port: port('CLAMAV_PORT', 3410),
    },
    // Every 5 minutes, as notification-service's DlqMonitor.
    dlqCheckIntervalMs: millis('FILE_DLQ_CHECK_INTERVAL_MS', 300_000),
    lifecycleIntervalMs: millis('FILE_LIFECYCLE_INTERVAL_MS', 3_600_000),
    intakeAddress,
    intake:
      env.INTAKE_IMAP_HOST === undefined
        ? null
        : {
            host: text('INTAKE_IMAP_HOST', 'localhost'),
            port: port('INTAKE_IMAP_PORT', 3143),
            secure: flag('INTAKE_IMAP_SECURE', false),
            username: required('INTAKE_IMAP_USERNAME'),
            password: required('INTAKE_IMAP_PASSWORD'),
            mailbox: text('INTAKE_IMAP_MAILBOX', 'INBOX'),
            address: intakeAddress,
            pollIntervalMs: millis('INTAKE_POLL_INTERVAL_MS', 300_000),
            authservId:
              env.INTAKE_AUTHSERV_ID === undefined
                ? null
                : text('INTAKE_AUTHSERV_ID', ''),
          },
  };

  if (errors.length > 0) {
    throw new Error(
      `Invalid environment configuration:\n  - ${errors.join('\n  - ')}`,
    );
  }
  return config;
}
