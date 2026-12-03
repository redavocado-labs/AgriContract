import type { NotificationKind } from '../../domain/notification-log';
import type { OtpSmsPurpose, OtpSmsRequest } from './otp-sms-request';
import { vietnamInstant } from '../vietnam-time';

/*
 * The SMS codes of D141 (design §2.3), sent by user-service. Same endpoint
 * rules as the OTP email: event_id holds the caller's requestId, and
 * notificationType is part of the dedup key, so do not rename it. Written
 * after D146, so they start at v1.
 *
 * Mocean replaces the text with its own fixed template and keeps only the
 * code (design §2.3), so the text matters where the MailHog adapter shows it:
 * dev, CI and rehearsals. It is short: one SMS is 70 characters of
 * Vietnamese, so it says what the code is for, when it expires, and not to
 * share it.
 */
export const OTP_SMS_EVENT_TYPE = 'notification.otp_sms_requested';

export const VERIFY_PHONE_OTP_KIND = {
  eventType: OTP_SMS_EVENT_TYPE,
  notificationType: 'VERIFY_PHONE_OTP',
  templateVersion: 'otp-sms-verify-phone/v1',
} as const satisfies NotificationKind;

export const RECOVER_ACCOUNT_OTP_KIND = {
  eventType: OTP_SMS_EVENT_TYPE,
  notificationType: 'RECOVER_ACCOUNT_OTP',
  templateVersion: 'otp-sms-recover-account/v1',
} as const satisfies NotificationKind;

/** notification_logs.subject of an SMS, which has none; also the MailHog subject (design §2.3). */
export const SMS_SUBJECT = 'SMS';

export interface OtpSmsTemplate {
  kind: NotificationKind;
  /** Stored in notification_logs.body in place of the text, which holds the OTP. */
  logBody: string;
  /** What the code is for, before the code. */
  purpose: string;
}

const logBody = (templateVersion: string) =>
  `[${templateVersion}: body not stored, it contains the OTP]`;

export const OTP_SMS_TEMPLATES: Record<OtpSmsPurpose, OtpSmsTemplate> = {
  VERIFY_PHONE: {
    kind: VERIFY_PHONE_OTP_KIND,
    logBody: logBody(VERIFY_PHONE_OTP_KIND.templateVersion),
    purpose: 'mã xác minh số điện thoại',
  },
  RECOVER_ACCOUNT: {
    kind: RECOVER_ACCOUNT_OTP_KIND,
    logBody: logBody(RECOVER_ACCOUNT_OTP_KIND.templateVersion),
    purpose: 'mã lấy lại tài khoản',
  },
};

/** The text of the SMS; the code stands alone so a phone can offer to copy it. */
export function renderOtpSms(request: OtpSmsRequest): string {
  const template = OTP_SMS_TEMPLATES[request.purpose];
  return [
    `AgriContract: ${template.purpose} của bạn là`,
    request.otpCode,
    `Hết hạn: ${vietnamInstant(new Date(request.expiresAt))}.`,
    'Không đưa mã này cho bất kỳ ai.',
  ].join('\n');
}
