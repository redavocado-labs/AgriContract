/**
 * Environment of notification-service. Names and defaults are the ones the Java
 * service reads (application.yml), plus RABBITMQ_PORT and MAIL_FROM, so compose
 * does not change. Inject as `ConfigService<AppConfig, true>` and read with
 * `config.get('db', { infer: true })`.
 */
export interface AppConfig {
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
  mail: {
    host: string;
    port: number;
    from: string;
    /** MAIL_SECURE: TLS from the first byte (port 465) instead of STARTTLS. */
    secure: boolean;
    /** MAIL_USER and MAIL_PASSWORD, set together; null is MailHog, no login. Never logged. */
    auth: { user: string; pass: string } | null;
  };
  serverPort: number;
  /**
   * X-Internal-Secret of service-to-service calls (golden-flow-api.yaml
   * serviceAuth), the same SERVICE_INTERNAL_SECRET as the Java services.
   * Required, without a default: a known value would let anyone who reaches
   * the port send OTP emails and SMS (#984).
   */
  serviceInternalSecret: string;
  /**
   * X-Gateway-Secret of the user-facing routes (/api/v1/notifications/**,
   * /ws/v1/notifications, D147). Required, without a default, as in every
   * other service: a known value would let anyone who reaches the port act
   * as any user.
   */
  gatewayInternalSecret: string;
  /**
   * `notification.operatorEmail` (design §7): where the staff alerts go,
   * which name no recipient of their own (Level 1.5 inspection waiting for an
   * inspector, D49). Null when OPERATOR_EMAIL is absent or blank: the service
   * still starts, since every other email works without it, and each staff
   * alert is dead-lettered with a message that names the variable.
   */
  operatorEmail: string | null;
  /**
   * Base URL of file-service (FILE_SERVICE_URL), whose
   * GET /internal/v1/files/{fileId} gives the final contract PDF the
   * document-ready email attaches (design §3.3). Same variable name and
   * default port as inspection-service.
   */
  fileServiceUrl: string;
  /**
   * Where people open the web app (WEB_APP_URL, no trailing slash): the base
   * of the links in the organisation notices and invitations (D132), such as
   * the legal representative's "Không phải tôi ủy quyền / Thu hồi ngay" link.
   * Defaults to the Vite dev server, the gateway's default CORS origin.
   */
  webAppUrl: string;
  /**
   * The SMS port of the OTP SMS (design §2.3, D141). `mailhog` (default)
   * mails every SMS to `<number>@sms.local`; `mocean` sends the numbers of
   * `realNumbers` through MoceanAPI and still mails every other one.
   */
  sms: {
    adapter: SmsAdapterName;
    realNumbers: string[];
    /** SMS_MAIL_HOST and SMS_MAIL_PORT: the MailHog of those mails, never MAIL_HOST, which may be a real provider. */
    mailhog: { host: string; port: number };
    /** Null unless the adapter is `mocean`. Never logged. */
    mocean: { token: string; from: string; url: string } | null;
  };
}

export const SMS_ADAPTERS = ['mailhog', 'mocean'] as const;
export type SmsAdapterName = (typeof SMS_ADAPTERS)[number];

/** The number form of OtpSmsRequest.recipientPhone. */
const PHONE = /^84[0-9]{9,10}$/;

/** As loose as the address check of the command parsers: `format: email` decides the rest. */
const EMAIL = /^[^\s@]+@[^\s@]+$/;

/**
 * `ConfigModule.forRoot({ validate })` hook. A missing variable takes its
 * default; an empty value or a port outside 1–65535 is an error. All errors are
 * reported together and startup fails.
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

  /** Absent or blank is null; anything else must look like one address. */
  const optionalEmail = (name: string): string | null => {
    const value = env[name];
    if (value === undefined) return null;
    if (typeof value !== 'string') {
      errors.push(`${name} must be an email address`);
      return null;
    }
    const trimmed = value.trim();
    if (trimmed === '') return null;
    if (!EMAIL.test(trimmed)) {
      errors.push(`${name} must be an email address`);
      return null;
    }
    return trimmed;
  };

  /** An http(s) URL, kept without its trailing slashes. */
  const httpUrl = (name: string, fallback: string): string => {
    const value = text(name, fallback).trim();
    if (!/^https?:\/\/[^\s/]+\S*$/.test(value)) {
      errors.push(`${name} must be an http or https URL`);
      return fallback;
    }
    return value.replace(/\/+$/, '');
  };

  /*
   * SMS_ADAPTER, SMS_REAL_NUMBERS (comma-separated, 84… form),
   * SMS_MAIL_HOST and SMS_MAIL_PORT (the MailHog of the SMS mails) and, for
   * mocean, MOCEAN_API_TOKEN (required; a secret: no error quotes it),
   * MOCEAN_FROM and MOCEAN_API_URL.
   */
  const sms = (): AppConfig['sms'] => {
    const adapter = text('SMS_ADAPTER', 'mailhog').trim();
    if (!(SMS_ADAPTERS as readonly string[]).includes(adapter)) {
      errors.push(`SMS_ADAPTER must be one of ${SMS_ADAPTERS.join(', ')}`);
    }
    const rawNumbers = env.SMS_REAL_NUMBERS;
    const realNumbers =
      typeof rawNumbers === 'string'
        ? rawNumbers
            .split(',')
            .map((n) => n.trim())
            .filter((n) => n !== '')
        : [];
    if (realNumbers.some((n) => !PHONE.test(n))) {
      errors.push('SMS_REAL_NUMBERS must list numbers like 84912345678');
    }
    const mailhog = {
      host: text('SMS_MAIL_HOST', 'localhost'),
      port: port('SMS_MAIL_PORT', 1025),
    };
    if (adapter !== 'mocean') {
      return { adapter: 'mailhog', realNumbers, mailhog, mocean: null };
    }
    const token = env.MOCEAN_API_TOKEN;
    if (typeof token !== 'string' || token.trim() === '') {
      errors.push('MOCEAN_API_TOKEN is required when SMS_ADAPTER is mocean');
    }
    return {
      adapter: 'mocean',
      realNumbers,
      mailhog,
      mocean: {
        token: typeof token === 'string' ? token.trim() : '',
        from: text('MOCEAN_FROM', 'AgriContract').trim(),
        url: httpUrl('MOCEAN_API_URL', 'https://rest.moceanapi.com/rest/2/sms'),
      },
    };
  };

  /** Compose passes an unset variable as '', so blank means unset. No error quotes a value. */
  const mailAuth = (): AppConfig['mail']['auth'] => {
    const [user, pass] = [env.MAIL_USER, env.MAIL_PASSWORD].map((value) =>
      typeof value === 'string' ? value.trim() : '',
    );
    if ((user === '') !== (pass === '')) {
      errors.push('MAIL_USER and MAIL_PASSWORD must be set together');
    }
    return user !== '' && pass !== '' ? { user, pass } : null;
  };

  const flag = (name: string): boolean => {
    const value = env[name];
    if (value === undefined || value === '' || value === 'false') return false;
    if (value !== 'true') errors.push(`${name} must be true or false`);
    return value === 'true';
  };

  const required = (name: string): string => {
    const value = env[name];
    if (typeof value !== 'string' || value.trim() === '') {
      errors.push(`${name} is required`);
      return '';
    }
    return value;
  };

  const config: AppConfig = {
    db: {
      host: text('DB_HOST', 'localhost'),
      port: port('DB_PORT', 3311),
      name: text('DB_NAME', 'notification_db'),
      username: text('DB_USERNAME', 'root'),
      password: text('DB_PASSWORD', 'password'),
    },
    rabbitmq: {
      host: text('RABBITMQ_HOST', 'localhost'),
      port: port('RABBITMQ_PORT', 5672),
      username: text('RABBITMQ_USERNAME', 'guest'),
      password: text('RABBITMQ_PASSWORD', 'guest'),
    },
    mail: {
      host: text('MAIL_HOST', 'localhost'),
      port: port('MAIL_PORT', 1025),
      from: text('MAIL_FROM', 'noreply@agricontract.com'),
      secure: flag('MAIL_SECURE'),
      auth: mailAuth(),
    },
    serverPort: port('SERVER_PORT', 8085),
    serviceInternalSecret: required('SERVICE_INTERNAL_SECRET'),
    gatewayInternalSecret: required('GATEWAY_INTERNAL_SECRET'),
    operatorEmail: optionalEmail('OPERATOR_EMAIL'),
    fileServiceUrl: text('FILE_SERVICE_URL', 'http://localhost:8089'),
    webAppUrl: httpUrl('WEB_APP_URL', 'http://localhost:5173'),
    sms: sms(),
  };

  if (errors.length > 0) {
    throw new Error(
      `Invalid environment configuration:\n  - ${errors.join('\n  - ')}`,
    );
  }
  return config;
}
