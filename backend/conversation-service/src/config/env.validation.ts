/**
 * Environment of conversation-service. Inject as `ConfigService<AppConfig, true>`
 * and read with `config.get('db', { infer: true })`.
 */
export interface AppConfig {
  serverPort: number;
  db: {
    host: string;
    port: number;
    name: string;
    username: string;
    password: string;
  };
  rabbitmq: {
    host: string;
    port: number;
    username: string;
    password: string;
  };
  /** X-Gateway-Secret the gateway adds to every request it routes (api-gateway design §2). */
  gatewaySecret: string;
  /** X-Internal-Secret of service-to-service calls (serviceAuth). */
  serviceInternalSecret: string;
  /** user-service: getOrganizationMembershipInternal. */
  userServiceUrl: string;
  /** contract-service: getContractDisputeStatus. */
  contractServiceUrl: string;
  /** product-service: getListingOwnerInternal (D150). */
  productServiceUrl: string;
  /** rfq-service: getRfqSummaryInternal; null leaves rfqSummary null. */
  rfqServiceUrl: string | null;
  /** How long a membership read may come from the cache (reads only). */
  membershipCacheMs: number;
}

/**
 * `ConfigModule.forRoot({ validate })` hook. A missing variable takes its
 * default; an empty value, a bad port or URL is an error. All errors are
 * reported together and startup fails.
 */
export function validate(env: Record<string, unknown>): AppConfig {
  const errors: string[] = [];

  const raw = (name: string): string | undefined => {
    const value = env[name];
    return typeof value === 'string' ? value.trim() : undefined;
  };
  const text = (name: string, fallback: string | null): string => {
    const value = raw(name);
    if (value === undefined && env[name] === undefined) {
      if (fallback === null) errors.push(`${name} must be set`);
      return fallback ?? '';
    }
    if (!value) errors.push(`${name} must not be empty`);
    return value ?? '';
  };
  const integer = (
    name: string,
    fallback: number,
    min: number,
    max: number,
  ) => {
    if (env[name] === undefined) return fallback;
    const value = Number(raw(name));
    if (!Number.isInteger(value) || value < min || value > max) {
      errors.push(`${name} must be an integer from ${min} to ${max}`);
      return fallback;
    }
    return value;
  };
  const port = (name: string, fallback: number) =>
    integer(name, fallback, 1, 65_535);
  const url = (name: string, fallback: string | null): string | null => {
    if (env[name] === undefined && fallback === null) return null;
    const value = text(name, fallback).replace(/\/+$/, '');
    try {
      const { protocol } = new URL(value);
      if (protocol !== 'http:' && protocol !== 'https:') throw new Error();
    } catch {
      errors.push(`${name} must be an http(s) URL`);
    }
    return value;
  };

  const config: AppConfig = {
    serverPort: port('SERVER_PORT', 8094),
    db: {
      host: text('DB_HOST', 'localhost'),
      port: port('DB_PORT', 3319),
      name: text('DB_NAME', 'conversation_db'),
      username: text('DB_USERNAME', 'root'),
      password: text('DB_PASSWORD', 'password'),
    },
    rabbitmq: {
      host: text('RABBITMQ_HOST', 'localhost'),
      port: port('RABBITMQ_PORT', 5672),
      username: text('RABBITMQ_USERNAME', 'guest'),
      password: text('RABBITMQ_PASSWORD', 'guest'),
    },
    gatewaySecret: text('GATEWAY_INTERNAL_SECRET', null),
    serviceInternalSecret: text('SERVICE_INTERNAL_SECRET', null),
    userServiceUrl: url('USER_SERVICE_URL', 'http://localhost:8081') ?? '',
    contractServiceUrl:
      url('CONTRACT_SERVICE_URL', 'http://localhost:8083') ?? '',
    productServiceUrl:
      url('PRODUCT_SERVICE_URL', 'http://localhost:8082') ?? '',
    rfqServiceUrl: url('RFQ_SERVICE_URL', null),
    membershipCacheMs: integer('MEMBERSHIP_CACHE_SECONDS', 30, 0, 300) * 1_000,
  };

  if (errors.length > 0) {
    throw new Error(`Invalid environment: ${errors.join('; ')}`);
  }
  return config;
}
