import {
  FakeSmsPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import { otpSmsRequest } from '../../../test/support/otp';
import {
  NotificationChannel,
  NotificationStatus,
} from '../../domain/notification-log';
import { renderOtpSms } from './otp-sms-template';
import {
  OtpSmsDeliveryError,
  OtpSmsInProgressError,
  OtpSmsLogUnavailableError,
  SendOtpSmsUseCase,
} from './send-otp-sms.use-case';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const sms = new FakeSmsPort();
  const errors: string[] = [];
  const useCase = new SendOtpSmsUseCase(logs, sms, {
    error: (line: string) => errors.push(line),
  });
  return { logs, sms, errors, useCase };
}

const keyOf = (
  request = otpSmsRequest(),
  notificationType = 'VERIFY_PHONE_OTP',
) => ({
  eventId: request.requestId,
  recipientEmail: request.recipientPhone,
  notificationType,
});

describe('SendOtpSmsUseCase', () => {
  it('sends the code to the number and records an SMS row without the code', async () => {
    const { logs, sms, useCase } = setup();
    const request = otpSmsRequest();

    await expect(useCase.execute(request)).resolves.toBe('SENT');

    expect(sms.sent).toEqual([
      { to: '84912345678', text: renderOtpSms(request) },
    ]);
    const row = logs.get(keyOf());
    expect(row).toMatchObject({
      status: NotificationStatus.SENT,
      channel: NotificationChannel.SMS,
      eventType: 'notification.otp_sms_requested',
      templateVersion: 'otp-sms-verify-phone/v1',
      recipientUserId: request.recipientUserId,
      subject: 'SMS',
      providerMessageId: 'sms-1',
    });
    expect(JSON.stringify(row)).not.toContain(request.otpCode);
  });

  it('records a RECOVER_ACCOUNT code under its own type and template', async () => {
    const { logs, useCase } = setup();
    const request = otpSmsRequest({ purpose: 'RECOVER_ACCOUNT' });

    await useCase.execute(request);

    expect(logs.get(keyOf(request, 'RECOVER_ACCOUNT_OTP'))).toMatchObject({
      templateVersion: 'otp-sms-recover-account/v1',
    });
  });

  it('a repeated requestId after SENT sends nothing', async () => {
    const { sms, useCase } = setup();

    await useCase.execute(otpSmsRequest());
    await expect(useCase.execute(otpSmsRequest())).resolves.toBe(
      'ALREADY_SENT',
    );

    expect(sms.sent).toHaveLength(1);
  });

  it('a refused SMS is a 502 with a code only, recorded FAILED, and the next call sends it', async () => {
    const { logs, sms, useCase } = setup();
    sms.failFor.add('84912345678');

    const failure = useCase.execute(otpSmsRequest());
    await expect(failure).rejects.toBeInstanceOf(OtpSmsDeliveryError);
    await expect(failure).rejects.toThrow(
      'OTP request 6e1f2a3b-4c5d-4e6f-8a7b-9c0d1e2f3a4b: SMS delivery failed (MOCEAN_STATUS_1)',
    );
    expect(logs.get(keyOf())?.status).toBe(NotificationStatus.FAILED);

    sms.failFor.clear();
    await expect(useCase.execute(otpSmsRequest())).resolves.toBe('SENT');
    expect(sms.sent).toHaveLength(1);
  });

  it('a live claim of another call is a 503 at once', async () => {
    const { logs, sms, useCase } = setup();
    const request = otpSmsRequest();
    logs.seed(keyOf(request), NotificationStatus.PENDING);

    await expect(useCase.execute(request)).rejects.toBeInstanceOf(
      OtpSmsInProgressError,
    );
    expect(sms.sent).toHaveLength(0);
  });

  it('an unreadable log is a 503 and nothing is sent', async () => {
    const { logs, sms, useCase } = setup();
    jest
      .spyOn(logs, 'claim')
      .mockRejectedValue(
        Object.assign(new Error('x'), { code: 'ECONNREFUSED' }),
      );

    await expect(useCase.execute(otpSmsRequest())).rejects.toBeInstanceOf(
      OtpSmsLogUnavailableError,
    );
    expect(sms.sent).toHaveLength(0);
  });
});
