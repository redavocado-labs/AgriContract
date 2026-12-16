import {
  NotificationChannel,
  NotificationLog,
} from '../../domain/notification-log';
import { CLAIM_LEASE_MS, type SenderLogger } from '../notification-sender';
import { NotificationError, failureCode } from '../notification-errors';
import type { NotificationLogRepository } from '../ports/notification-log.repository';
import {
  SmsDeliveryError,
  type SmsPort,
  type SmsReceipt,
} from '../ports/sms.port';
import type { OtpSmsRequest } from './otp-sms-request';
import {
  OTP_SMS_TEMPLATES,
  SMS_SUBJECT,
  renderOtpSms,
} from './otp-sms-template';
import type { OtpEmailResult } from './send-otp-email.use-case';

/*
 * Errors carry the requestId (the caller's otpId) and a failure code only:
 * never the number, the OTP or a provider text.
 */

/** 502: the SMS provider did not accept the code. */
export class OtpSmsDeliveryError extends NotificationError {
  constructor(
    readonly requestId: string,
    readonly code: string,
  ) {
    super(`OTP request ${requestId}: SMS delivery failed (${code})`);
  }
}

/** 503: another call with the same requestId is sending this SMS right now. */
export class OtpSmsInProgressError extends NotificationError {
  constructor(readonly requestId: string) {
    super(`OTP request ${requestId}: another call is sending this SMS`);
  }
}

/** 503: notification_logs could not be read or written before sending. */
export class OtpSmsLogUnavailableError extends NotificationError {
  constructor(
    readonly requestId: string,
    readonly code: string,
  ) {
    super(`OTP request ${requestId}: notification log unavailable (${code})`);
  }
}

export type OtpSmsResult = OtpEmailResult;

/**
 * Sends an OTP by SMS synchronously (design §2.3, D141): the code that
 * verifies the phone of a profile, or the one that recovers an account whose
 * email is lost. Same rules as SendOtpEmailUseCase: the call is claimed in
 * notification_logs by (requestId, recipientPhone, VERIFY_PHONE_OTP or
 * RECOVER_ACCOUNT_OTP) before sending, with channel SMS and the number in
 * recipient_email, so a repeated call never sends twice; a FAILED row is sent
 * again, a live PENDING claim answers 503 at once; nothing is retried in the
 * background; the stored body is a placeholder.
 */
export class SendOtpSmsUseCase {
  constructor(
    private readonly logs: NotificationLogRepository,
    private readonly sms: SmsPort,
    private readonly logger: SenderLogger,
  ) {}

  async execute(request: OtpSmsRequest): Promise<OtpSmsResult> {
    const { requestId, recipientUserId, recipientPhone } = request;
    const template = OTP_SMS_TEMPLATES[request.purpose];
    const log = NotificationLog.create(
      requestId,
      template.kind,
      recipientPhone,
      NotificationChannel.SMS,
      SMS_SUBJECT,
      template.logBody,
      recipientUserId,
    );

    let claim;
    try {
      claim = await this.logs.claim(log, CLAIM_LEASE_MS);
    } catch (err) {
      throw new OtpSmsLogUnavailableError(requestId, failureCode(err));
    }
    if (claim === 'ALREADY_SENT') return 'ALREADY_SENT';
    if (claim === 'IN_PROGRESS') throw new OtpSmsInProgressError(requestId);

    let receipt: SmsReceipt;
    try {
      receipt = await this.sms.send({
        to: recipientPhone,
        text: renderOtpSms(request),
      });
    } catch (err) {
      const code =
        err instanceof SmsDeliveryError ? err.code : failureCode(err);
      await this.logs
        .markFailed(log.key, code)
        .catch((logErr: unknown) =>
          this.logger.error(
            `OTP request ${requestId}: could not record FAILED (${failureCode(logErr)})`,
          ),
        );
      throw new OtpSmsDeliveryError(requestId, code);
    }

    // The provider accepted it: the call succeeds even if this write fails
    // (a later repeat may then send a duplicate, never lose the code).
    await this.logs
      .markSent(log.key, receipt.providerMessageId)
      .catch((err: unknown) =>
        this.logger.error(
          `OTP request ${requestId}: SMS sent but could not record SENT (${failureCode(err)})`,
        ),
      );
    return 'SENT';
  }
}
