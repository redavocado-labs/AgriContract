import { validate as validateEnv } from './env.validation';

const SECRETS = {
  GATEWAY_INTERNAL_SECRET: 'gateway-test',
  SERVICE_INTERNAL_SECRET: 'service-test',
};
/** The two secrets have no default: every case below sets them. */
const validate = (env: Record<string, unknown>) =>
  validateEnv({ ...SECRETS, ...env });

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
      mail: {
        host: 'localhost',
        port: 1025,
        from: 'noreply@agricontract.com',
        secure: false,
        auth: null,
      },
      serverPort: 8085,
      serviceInternalSecret: 'service-test',
      gatewayInternalSecret: 'gateway-test',
      operatorEmail: null,
      fileServiceUrl: 'http://localhost:8089',
      webAppUrl: 'http://localhost:5173',
      sms: {
        adapter: 'mailhog',
        realNumbers: [],
        mailhog: { host: 'localhost', port: 1025 },
        mocean: null,
      },
    });
  });

  it('reads the SMTP login and MAIL_SECURE; blank, as compose passes them, is unset', () => {
    expect(
      validate({
        MAIL_USER: 'demo@example.test',
        MAIL_PASSWORD: 'app-password',
        MAIL_SECURE: 'true',
      }).mail,
    ).toMatchObject({
      secure: true,
      auth: { user: 'demo@example.test', pass: 'app-password' },
    });
    expect(
      validate({ MAIL_USER: '', MAIL_PASSWORD: '', MAIL_SECURE: '' }).mail,
    ).toMatchObject({ secure: false, auth: null });
    expect(() => validate({ MAIL_SECURE: 'yes' })).toThrow(
      'MAIL_SECURE must be true or false',
    );
  });

  it.each([
    [{ MAIL_USER: 'demo@example.test' }],
    [{ MAIL_PASSWORD: 'app-password', MAIL_USER: ' ' }],
  ])('refuses half an SMTP login, quoting no password', (env) => {
    expect(() => validate(env)).toThrow(
      'MAIL_USER and MAIL_PASSWORD must be set together',
    );
    expect(() => validate(env)).not.toThrow(/app-password/);
  });

  it('reads the Mocean settings only with SMS_ADAPTER=mocean, and needs its token then', () => {
    expect(
      validate({
        SMS_ADAPTER: 'mocean',
        SMS_REAL_NUMBERS: ' 84912345678, 841234567890 ,',
        MOCEAN_API_TOKEN: ' apit-x ',
      }).sms,
    ).toEqual({
      adapter: 'mocean',
      realNumbers: ['84912345678', '841234567890'],
      mailhog: { host: 'localhost', port: 1025 },
      mocean: {
        token: 'apit-x',
        from: 'AgriContract',
        url: 'https://rest.moceanapi.com/rest/2/sms',
      },
    });
    expect(validate({ MOCEAN_API_TOKEN: 'apit-x' }).sms.mocean).toBeNull();
    expect(() => validate({ SMS_ADAPTER: 'mocean' })).toThrow(
      'MOCEAN_API_TOKEN is required when SMS_ADAPTER is mocean',
    );
  });

  it('rejects an unknown adapter and a number not in the 84… form, quoting no token', () => {
    expect(() => validate({ SMS_ADAPTER: 'twilio' })).toThrow(
      'SMS_ADAPTER must be one of mailhog, mocean',
    );
    expect(() => validate({ SMS_REAL_NUMBERS: '0912345678' })).toThrow(
      'SMS_REAL_NUMBERS must list numbers like 84912345678',
    );
    expect(() =>
      validate({
        SMS_ADAPTER: 'mocean',
        MOCEAN_API_TOKEN: 'apit-secret',
        SMS_REAL_NUMBERS: 'x',
      }),
    ).not.toThrow(/apit-secret/);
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

  it.each(['GATEWAY_INTERNAL_SECRET', 'SERVICE_INTERNAL_SECRET'])(
    'requires %s: no default, not blank',
    (name) => {
      for (const value of [undefined, '', '  ']) {
        expect(() => validate({ [name]: value })).toThrow(
          `${name} is required`,
        );
      }
    },
  );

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
