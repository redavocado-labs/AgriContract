import { Logger, type INestApplication } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import request from 'supertest';
import type { App } from 'supertest/types';
import {
  FakeSmsPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import { otpSmsRequest } from '../../../test/support/otp';
import { APP_OPTIONS } from '../../app.options';
import { SendOtpSmsUseCase } from '../../application/otp/send-otp-sms.use-case';
import { validate } from '../../config/env.validation';
import { NotificationStatus } from '../../domain/notification-log';
import type { ErrorEnvelope } from './error-envelope.filter';
import { InternalSecretGuard } from './internal-secret.guard';
import { OtpSmsController } from './otp-sms.controller';

const PATH = '/internal/v1/notifications/otp-sms';
const SECRET = 'test-internal-secret';

describe('POST /internal/v1/notifications/otp-sms', () => {
  let app: INestApplication;
  let logs: InMemoryNotificationLogRepository;
  let sms: FakeSmsPort;
  let logged: string[];
  const body = otpSmsRequest();
  const key = {
    eventId: body.requestId,
    recipientEmail: body.recipientPhone,
    notificationType: 'VERIFY_PHONE_OTP',
  };

  beforeEach(async () => {
    logs = new InMemoryNotificationLogRepository();
    sms = new FakeSmsPort();
    logged = [];
    for (const level of ['log', 'warn', 'error', 'debug'] as const) {
      jest
        .spyOn(Logger.prototype, level)
        .mockImplementation((...args: unknown[]) => {
          logged.push(args.map(String).join(' '));
        });
    }
    const moduleRef = await Test.createTestingModule({
      imports: [
        ConfigModule.forRoot({
          isGlobal: true,
          ignoreEnvFile: true,
          validate: () =>
            validate({
              SERVICE_INTERNAL_SECRET: SECRET,
              GATEWAY_INTERNAL_SECRET: 'gateway-test',
            }),
        }),
      ],
      controllers: [OtpSmsController],
      providers: [
        InternalSecretGuard,
        {
          provide: SendOtpSmsUseCase,
          useFactory: () =>
            new SendOtpSmsUseCase(logs, sms, new Logger('test')),
        },
      ],
    }).compile();
    app = moduleRef.createNestApplication(APP_OPTIONS);
    await app.init();
  });

  afterEach(async () => {
    await app.close();
    jest.restoreAllMocks();
  });

  const post = () =>
    request(app.getHttpServer() as App)
      .post(PATH)
      .set('X-Internal-Secret', SECRET);

  const codeOf = (res: request.Response) => (res.body as ErrorEnvelope).code;

  const expectNoLeak = (res: request.Response) => {
    const outputs = [res.text, ...logged].join('\n');
    expect(outputs).not.toContain(body.otpCode);
    expect(outputs).not.toContain(body.recipientPhone);
  };

  it('returns 200 with an empty body once the provider accepted the SMS, and 200 again without a second one', async () => {
    const res = await post().send(body);

    expect(res.status).toBe(200);
    expect(res.text).toBe('');
    expect(sms.sent).toHaveLength(1);
    expect(logs.get(key)?.status).toBe(NotificationStatus.SENT);
    expectNoLeak(res);

    await post().send(body).expect(200);
    expect(sms.sent).toHaveLength(1);
  });

  it('returns 401 without the secret, and sends nothing', async () => {
    const res = await request(app.getHttpServer() as App)
      .post(PATH)
      .send(body);

    expect(res.status).toBe(401);
    expect(sms.sent).toHaveLength(0);
  });

  it('returns 400 naming the invalid fields only', async () => {
    const res = await post().send({ ...body, recipientPhone: '+84 912' });

    expect(res.status).toBe(400);
    expect(codeOf(res)).toBe('VALIDATION_ERROR');
    expect((res.body as ErrorEnvelope).message).toBe(
      'recipientPhone is invalid',
    );
    expect(sms.sent).toHaveLength(0);
  });

  it('returns 502 when the provider refuses, logging the requestId and code only', async () => {
    sms.failFor.add(body.recipientPhone);

    const res = await post().send(body);

    expect(res.status).toBe(502);
    expect(codeOf(res)).toBe('OTP_SMS_PROVIDER_FAILED');
    expect(logged.join('\n')).toContain(
      `OTP request ${body.requestId}: SMS delivery failed (MOCEAN_STATUS_1)`,
    );
    expectNoLeak(res);
  });

  it('returns 503 at once while another call sends the same requestId', async () => {
    logs.seed(key, NotificationStatus.PENDING);

    const res = await post().send(body);

    expect(res.status).toBe(503);
    expect(codeOf(res)).toBe('OTP_SMS_IN_PROGRESS');
    expect(sms.sent).toHaveLength(0);
  });
});
