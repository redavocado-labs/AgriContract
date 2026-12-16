import { validate as validateEnv } from './env.validation';

const GW = { GATEWAY_INTERNAL_SECRET: 'gateway-test' };
/** GATEWAY_INTERNAL_SECRET has no default: every case below sets it. */
const validate = (env: Record<string, unknown>) =>
  validateEnv({ ...GW, ...env });

describe('validate (env)', () => {
  it('uses the Java defaults when nothing is set', () => {
    expect(validate({})).toEqual({
      db: {
        host: 'localhost',
        port: 3311,
        name: 'notification_db',
        username: 'root',
        password: 'password',
      },
      rabbitmq: {
        host: 'localhost',
        port: 5672,
        username: 'guest',
        password: 'guest',
      },
      mail: { host: 'localhost', port: 1025, from: 'noreply@agricontract.com' },
      serverPort: 8085,
      serviceInternalSecret: 'changeme-internal',
      gatewayInternalSecret: 'gateway-test',
      operatorEmail: null,
      fileServiceUrl: 'http://localhost:8089',
      webAppUrl: 'http://localhost:5173',
    });
  });

  it('reads WEB_APP_URL without its trailing slash, and rejects one that is not http(s)', () => {
    expect(
      validate({ WEB_APP_URL: 'https://app.agricontract.vn/' }).webAppUrl,
    ).toBe('https://app.agricontract.vn');
    expect(() => validate({ WEB_APP_URL: 'app.agricontract.vn' })).toThrow(
      'WEB_APP_URL must be an http or https URL',
    );
    expect(() => validate({ WEB_APP_URL: '' })).toThrow(
      'WEB_APP_URL must not be empty',
    );
  });

  it('requires GATEWAY_INTERNAL_SECRET: no default, not blank', () => {
    expect(() => validateEnv({})).toThrow(
      /GATEWAY_INTERNAL_SECRET is required/,
    );
    expect(() => validate({ GATEWAY_INTERNAL_SECRET: '  ' })).toThrow(
      /GATEWAY_INTERNAL_SECRET is required/,
    );
  });

  it('reads FILE_SERVICE_URL and rejects an empty one', () => {
    expect(
      validate({ FILE_SERVICE_URL: 'http://file-service:8089' }).fileServiceUrl,
    ).toBe('http://file-service:8089');
    expect(() => validate({ FILE_SERVICE_URL: ' ' })).toThrow(
      'FILE_SERVICE_URL must not be empty',
    );
  });

  it('reads OPERATOR_EMAIL, trimmed, and leaves a blank one unset', () => {
    expect(
      validate({ OPERATOR_EMAIL: ' ops@agricontract.test ' }).operatorEmail,
    ).toBe('ops@agricontract.test');
    expect(validate({ OPERATOR_EMAIL: '  ' }).operatorEmail).toBeNull();
  });

  it.each(['operator', 'ops@', 'a b@agricontract.test'])(
    'rejects OPERATOR_EMAIL "%s" at startup',
    (value) => {
      expect(() => validate({ OPERATOR_EMAIL: value })).toThrow(
        'OPERATOR_EMAIL must be an email address',
      );
    },
  );

  it('reads SERVICE_INTERNAL_SECRET and rejects an empty one', () => {
    expect(
      validate({ SERVICE_INTERNAL_SECRET: 's3cret' }).serviceInternalSecret,
    ).toBe('s3cret');
    expect(() => validate({ SERVICE_INTERNAL_SECRET: ' ' })).toThrow(
      'SERVICE_INTERNAL_SECRET must not be empty',
    );
  });

  it('reads values and converts ports to numbers', () => {
    const config = validate({
      DB_HOST: 'notification-db',
      DB_PORT: '3306',
      RABBITMQ_HOST: 'rabbitmq',
      RABBITMQ_PORT: ' 5673 ',
      MAIL_PORT: '2525',
      SERVER_PORT: '18085',
    });

    expect(config.db.host).toBe('notification-db');
    expect(config.db.port).toBe(3306);
    expect(config.rabbitmq).toMatchObject({ host: 'rabbitmq', port: 5673 });
    expect(config.mail.port).toBe(2525);
    expect(config.serverPort).toBe(18085);
  });

  it.each(['abc', '0', '65536', '-1', '80.5', '', ' '])(
    'rejects port value "%s"',
    (value) => {
      expect(() => validate({ DB_PORT: value })).toThrow(/DB_PORT/);
    },
  );

  it('reports every invalid variable at once without echoing secrets', () => {
    let message = '';
    try {
      validate({
        DB_PORT: 'abc',
        SERVER_PORT: '70000',
        DB_HOST: '',
        RABBITMQ_PASSWORD: '  ',
      });
    } catch (err) {
      message = (err as Error).message;
    }

    expect(message).toContain('DB_PORT must be an integer from 1 to 65535');
    expect(message).toContain('SERVER_PORT');
    expect(message).toContain('DB_HOST must not be empty');
    expect(message).toContain('RABBITMQ_PASSWORD must not be empty');
    expect(message.match(/\n {2}- /g)).toHaveLength(4);
  });
});
