import { ConfigModule } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import { SendOtpEmailUseCase } from './application/otp/send-otp-email.use-case';
import { OTP_EMAIL_PORT, type EmailPort } from './application/ports/email.port';
import { SMS_PORT, type SmsPort } from './application/ports/sms.port';
import { validate } from './config/env.validation';
import {
  CREATE_MAIL_TRANSPORT,
  NodemailerEmailAdapter,
} from './infrastructure/email/nodemailer-email.adapter';
import { OtpEmailController } from './infrastructure/http/otp-email.controller';
import { MYSQL_POOL } from './infrastructure/persistence/mysql.provider';
import { OtpEmailModule } from './otp-email.module';

/** The module with a fake transport, and what each mail was sent with: [transport options, to]. */
async function build(env: Record<string, string> = {}) {
  const sent: Array<[Record<string, unknown>, string]> = [];
  const create = jest.fn((options: Record<string, unknown>) => ({
    sendMail: jest.fn(({ to }: { to: string }) => {
      sent.push([options, to]);
      return Promise.resolve({});
    }),
  }));
  const moduleRef = await Test.createTestingModule({
    imports: [
      ConfigModule.forRoot({
        isGlobal: true,
        ignoreEnvFile: true,
        validate: () =>
          validate({
            GATEWAY_INTERNAL_SECRET: 'gateway-test',
            SERVICE_INTERNAL_SECRET: 'service-test',
            ...env,
          }),
      }),
      OtpEmailModule,
    ],
  })
    .overrideProvider(MYSQL_POOL)
    .useValue({})
    .overrideProvider(CREATE_MAIL_TRANSPORT)
    .useValue(create)
    .compile();
  return { moduleRef, create, sent };
}

describe('OtpEmailModule wiring', () => {
  it('builds the controller and use case with mail transports of short timeouts', async () => {
    const { moduleRef, create } = await build();

    expect(moduleRef.get(OtpEmailController)).toBeInstanceOf(
      OtpEmailController,
    );
    expect(moduleRef.get(SendOtpEmailUseCase)).toBeInstanceOf(
      SendOtpEmailUseCase,
    );
    expect(moduleRef.get(OTP_EMAIL_PORT)).toBeInstanceOf(
      NodemailerEmailAdapter,
    );
    expect(create).toHaveBeenCalledTimes(2);
    for (const [options] of create.mock.calls) {
      expect(options).toMatchObject({ socketTimeout: 2_500 });
    }
  });

  it.each([
    ['mailhog', { SMS_ADAPTER: 'mailhog' }],
    [
      'mocean, for a number not listed',
      {
        SMS_ADAPTER: 'mocean',
        SMS_REAL_NUMBERS: '84912345678',
        MOCEAN_API_TOKEN: 'apit-x',
      },
    ],
  ])(
    'with a real SMTP login, an SMS still goes to MailHog without it: %s',
    async (_case, sms) => {
      const { moduleRef, sent } = await build({
        MAIL_HOST: 'smtp.example.test',
        MAIL_PORT: '465',
        MAIL_USER: 'demo@example.test',
        MAIL_PASSWORD: 'app-password',
        MAIL_SECURE: 'true',
        SMS_MAIL_HOST: 'mailhog',
        SMS_MAIL_PORT: '2525',
        ...sms,
      });

      await moduleRef
        .get<SmsPort>(SMS_PORT)
        .send({ to: '84900000001', text: 'x' });
      await moduleRef
        .get<EmailPort>(OTP_EMAIL_PORT)
        .send({ to: 'buyer@example.test', subject: 's', body: 'b' });

      const [[smsServer, smsTo], [mailServer, mailTo]] = sent;
      expect(smsTo).toBe('84900000001@sms.local');
      expect(smsServer).toMatchObject({
        host: 'mailhog',
        port: 2525,
        secure: false,
        ignoreTLS: true,
      });
      expect(smsServer).not.toHaveProperty('auth');
      expect(mailTo).toBe('buyer@example.test');
      expect(mailServer).toMatchObject({
        host: 'smtp.example.test',
        port: 465,
        secure: true,
        requireTLS: true,
        auth: { user: 'demo@example.test', pass: 'app-password' },
      });
    },
  );
});
