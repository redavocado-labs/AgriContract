import { Logger, Module } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { SendOtpEmailUseCase } from './application/otp/send-otp-email.use-case';
import { SendOtpSmsUseCase } from './application/otp/send-otp-sms.use-case';
import { SMS_PORT, type SmsPort } from './application/ports/sms.port';
import { OTP_EMAIL_PORT, type EmailPort } from './application/ports/email.port';
import {
  NOTIFICATION_LOG_REPOSITORY,
  type NotificationLogRepository,
} from './application/ports/notification-log.repository';
import type { AppConfig } from './config/env.validation';
import {
  CREATE_MAIL_TRANSPORT,
  NodemailerEmailAdapter,
  OTP_SMTP_TIMEOUTS,
  mailTransportFactory,
  type CreateMailTransport,
} from './infrastructure/email/nodemailer-email.adapter';
import { InternalSecretGuard } from './infrastructure/http/internal-secret.guard';
import { OtpEmailController } from './infrastructure/http/otp-email.controller';
import { OtpSmsController } from './infrastructure/http/otp-sms.controller';
import { MailHogSmsAdapter } from './infrastructure/sms/mailhog-sms.adapter';
import { MoceanSmsAdapter } from './infrastructure/sms/mocean-sms.adapter';
import { RoutingSmsAdapter } from './infrastructure/sms/routing-sms.adapter';
import { MysqlNotificationLogRepository } from './infrastructure/persistence/notification-log.mysql-repository';
import { PersistenceModule } from './infrastructure/persistence/persistence.module';

/**
 * Phase 2 synchronous OTPs, independent of RabbitMQ:
 * - email (#114): POST /internal/v1/notifications/otp-email
 *   -> SendOtpEmailUseCase -> notification_logs + SMTP with short timeouts;
 * - SMS (D141, #879): POST /internal/v1/notifications/otp-sms
 *   -> SendOtpSmsUseCase -> notification_logs + the SMS port, MailHog by
 *   default, Mocean for SMS_REAL_NUMBERS when SMS_ADAPTER is mocean.
 */
export function smsPortOf(
  sms: AppConfig['sms'],
  email: EmailPort,
  fetchImpl?: typeof fetch,
): SmsPort {
  const mailhog = new MailHogSmsAdapter(email);
  if (sms.mocean === null) return mailhog;
  return new RoutingSmsAdapter(
    new MoceanSmsAdapter({ ...sms.mocean, fetch: fetchImpl }),
    mailhog,
    new Set(sms.realNumbers),
  );
}

/** SMS_MAIL_HOST without a login: never the server or the login of MAIL_* (design §2.3). */
const smsMailHog = (
  config: ConfigService<AppConfig, true>,
  create: CreateMailTransport,
): EmailPort => {
  const mail: AppConfig['mail'] = {
    ...config.get('sms', { infer: true }).mailhog,
    from: config.get('mail', { infer: true }).from,
    secure: false,
    auth: null,
  };
  return new NodemailerEmailAdapter(
    new ConfigService<AppConfig, true>({ mail }),
    create,
    OTP_SMTP_TIMEOUTS,
  );
};

@Module({
  imports: [PersistenceModule],
  controllers: [OtpEmailController, OtpSmsController],
  providers: [
    {
      provide: NOTIFICATION_LOG_REPOSITORY,
      useClass: MysqlNotificationLogRepository,
    },
    mailTransportFactory,
    {
      provide: OTP_EMAIL_PORT,
      inject: [ConfigService, CREATE_MAIL_TRANSPORT],
      useFactory: (
        config: ConfigService<AppConfig, true>,
        create: CreateMailTransport,
      ) => new NodemailerEmailAdapter(config, create, OTP_SMTP_TIMEOUTS),
    },
    {
      provide: SendOtpEmailUseCase,
      inject: [NOTIFICATION_LOG_REPOSITORY, OTP_EMAIL_PORT],
      useFactory: (logs: NotificationLogRepository, email: EmailPort) =>
        new SendOtpEmailUseCase(
          logs,
          email,
          new Logger(SendOtpEmailUseCase.name),
        ),
    },
    {
      provide: SMS_PORT,
      inject: [ConfigService, CREATE_MAIL_TRANSPORT],
      useFactory: (
        config: ConfigService<AppConfig, true>,
        create: CreateMailTransport,
      ) =>
        smsPortOf(
          config.get('sms', { infer: true }),
          smsMailHog(config, create),
        ),
    },
    {
      provide: SendOtpSmsUseCase,
      inject: [NOTIFICATION_LOG_REPOSITORY, SMS_PORT],
      useFactory: (logs: NotificationLogRepository, sms: SmsPort) =>
        new SendOtpSmsUseCase(logs, sms, new Logger(SendOtpSmsUseCase.name)),
    },
    InternalSecretGuard,
  ],
})
export class OtpEmailModule {}
