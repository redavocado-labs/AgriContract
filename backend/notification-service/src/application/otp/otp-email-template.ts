import type { NotificationKind } from '../../domain/notification-log';
import type { OtpEmailRequest, OtpPurpose } from './otp-email-request';
import { vietnamInstant } from '../vietnam-time';

/** Template identity, stored in notification_logs.template_version (design §3.1). */
export const OTP_EMAIL_TEMPLATE_VERSION = 'otp-email/v2';

/*
 * The kind of the OTP email (#115). This endpoint is a synchronous command,
 * not a queue event, so eventType names the command the way the Phase 2
 * notification commands are named, and event_id holds the caller's requestId
 * (design §2.2). notificationType is stored in notification_logs and is part
 * of the dedup key: do not rename it.
 */
export const OTP_EMAIL_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'CONTRACT_SIGNING_OTP',
  templateVersion: OTP_EMAIL_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const OTP_EMAIL_SUBJECT = '[AgriContract] Mã OTP ký hợp đồng';

/**
 * Stored in notification_logs.body instead of the rendered text, which holds
 * the OTP (design §2.2: the OTP is rendered in memory and never stored).
 */
export const OTP_EMAIL_LOG_BODY = logBody(OTP_EMAIL_TEMPLATE_VERSION);

/*
 * The code that confirms a party's request to cancel a SIGNED contract whose
 * deposit lock failed (purpose CANCEL_ACTIVATION, D42). Design §2.2: same
 * endpoint, dedup and log as the signing code, its own template and
 * notification_type. Same rule as above: do not rename notificationType.
 */
export const ACTIVATION_CANCEL_OTP_TEMPLATE_VERSION =
  'otp-activation-cancel/v2';

export const ACTIVATION_CANCEL_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'ACTIVATION_CANCEL_OTP',
  templateVersion: ACTIVATION_CANCEL_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const ACTIVATION_CANCEL_OTP_SUBJECT =
  '[AgriContract] Mã OTP huỷ hợp đồng';

export const ACTIVATION_CANCEL_OTP_LOG_BODY = logBody(
  ACTIVATION_CANCEL_OTP_TEMPLATE_VERSION,
);

/*
 * The code that proves the email given at registration (purpose VERIFY_EMAIL,
 * #344, D45), sent by user-service. Same endpoint, dedup and log as the
 * contract codes; there is no contract, so no contract line and no
 * fingerprint. Same rule as above: do not rename notificationType.
 */
export const VERIFY_EMAIL_OTP_TEMPLATE_VERSION = 'otp-verify-email/v2';

export const VERIFY_EMAIL_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'VERIFY_EMAIL_OTP',
  templateVersion: VERIFY_EMAIL_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const VERIFY_EMAIL_OTP_SUBJECT = '[AgriContract] Mã xác thực email';

export const VERIFY_EMAIL_OTP_LOG_BODY = logBody(
  VERIFY_EMAIL_OTP_TEMPLATE_VERSION,
);

/*
 * The codes that end a milestone dispute before the inspection report (D57,
 * milestone-escrow design §3.4), sent by contract-service: CONCEDE_DISPUTE
 * when a party accepts the other party's position, SETTLE_DISPUTE when a party
 * proposes or accepts an agreed seller entitlement. Contract purposes, so the
 * email names the contract and its fingerprint like the signing code. The
 * request carries neither the milestone nor the amount, so the email cannot
 * name them: the party sees both on screen. Same rule as above: do not rename
 * notificationType.
 */
export const CONCEDE_DISPUTE_OTP_TEMPLATE_VERSION = 'otp-concede-dispute/v2';

export const CONCEDE_DISPUTE_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'CONCEDE_DISPUTE_OTP',
  templateVersion: CONCEDE_DISPUTE_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const CONCEDE_DISPUTE_OTP_SUBJECT =
  '[AgriContract] Mã OTP chấp nhận yêu cầu của bên kia trong tranh chấp';

export const CONCEDE_DISPUTE_OTP_LOG_BODY = logBody(
  CONCEDE_DISPUTE_OTP_TEMPLATE_VERSION,
);

export const SETTLE_DISPUTE_OTP_TEMPLATE_VERSION = 'otp-settle-dispute/v2';

export const SETTLE_DISPUTE_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'SETTLE_DISPUTE_OTP',
  templateVersion: SETTLE_DISPUTE_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const SETTLE_DISPUTE_OTP_SUBJECT =
  '[AgriContract] Mã OTP thoả thuận giải quyết tranh chấp';

export const SETTLE_DISPUTE_OTP_LOG_BODY = logBody(
  SETTLE_DISPUTE_OTP_TEMPLATE_VERSION,
);

/*
 * The codes that end a contract (D137, consent-audit §3), sent by
 * contract-service: CONFIRM_MUTUAL_TERMINATION when a party accepts the
 * other party's proposal to end it by agreement, TERMINATE_FOR_BREACH when a
 * party ends it for the other party's breach after a decision in force.
 * Contract purposes, so the email names the contract and its fingerprint.
 * Written after D146, so they start at v1. Same rule as above: do not rename
 * notificationType.
 */
export const CONFIRM_MUTUAL_TERMINATION_OTP_TEMPLATE_VERSION =
  'otp-confirm-mutual-termination/v2';

export const CONFIRM_MUTUAL_TERMINATION_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'CONFIRM_MUTUAL_TERMINATION_OTP',
  templateVersion: CONFIRM_MUTUAL_TERMINATION_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const CONFIRM_MUTUAL_TERMINATION_OTP_SUBJECT =
  '[AgriContract] Mã OTP xác nhận chấm dứt hợp đồng theo thoả thuận';

export const CONFIRM_MUTUAL_TERMINATION_OTP_LOG_BODY = logBody(
  CONFIRM_MUTUAL_TERMINATION_OTP_TEMPLATE_VERSION,
);

export const TERMINATE_FOR_BREACH_OTP_TEMPLATE_VERSION =
  'otp-terminate-for-breach/v1';

export const TERMINATE_FOR_BREACH_OTP_KIND = {
  eventType: 'notification.otp_email_requested',
  notificationType: 'TERMINATE_FOR_BREACH_OTP',
  templateVersion: TERMINATE_FOR_BREACH_OTP_TEMPLATE_VERSION,
} as const satisfies NotificationKind;

export const TERMINATE_FOR_BREACH_OTP_SUBJECT =
  '[AgriContract] Mã OTP chấm dứt hợp đồng do bên kia vi phạm';

export const TERMINATE_FOR_BREACH_OTP_LOG_BODY = logBody(
  TERMINATE_FOR_BREACH_OTP_TEMPLATE_VERSION,
);

function logBody(templateVersion: string): string {
  return `[${templateVersion}: body not stored, it contains the OTP]`;
}

/** What the use case needs to claim and log the email of one purpose. */
export interface OtpEmailTemplate {
  kind: NotificationKind;
  subject: string;
  /** Stored in notification_logs.body in place of the text, which holds the OTP. */
  logBody: string;
  /** The lines before the code. */
  intro: readonly string[];
  /** The lines after the fingerprint, or after the expiry when there is no contract. */
  outro: readonly string[];
}

const DO_NOT_SHARE =
  'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ';

export const OTP_EMAIL_TEMPLATES: Record<OtpPurpose, OtpEmailTemplate> = {
  SIGN_CONTRACT: {
    kind: OTP_EMAIL_KIND,
    subject: OTP_EMAIL_SUBJECT,
    logBody: OTP_EMAIL_LOG_BODY,
    intro: ['Dùng mã dùng một lần này để ký hợp đồng trên AgriContract:'],
    outro: [
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không yêu cầu ký hợp đồng này, hãy bỏ qua email.',
    ],
  },
  CANCEL_ACTIVATION: {
    kind: ACTIVATION_CANCEL_OTP_KIND,
    subject: ACTIVATION_CANCEL_OTP_SUBJECT,
    logBody: ACTIVATION_CANCEL_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác nhận yêu cầu huỷ hợp đồng của bạn',
      'trên AgriContract. Hợp đồng đã ký nhưng chưa bắt đầu thực hiện, vì',
      'tiền cọc chưa phong tỏa được.',
    ],
    outro: [
      'Yêu cầu huỷ chỉ được ghi nhận khi bạn nhập mã này.',
      '',
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không yêu cầu huỷ hợp đồng này, hãy bỏ qua',
      'email: không có gì thay đổi nếu không có mã.',
    ],
  },
  CONCEDE_DISPUTE: {
    kind: CONCEDE_DISPUTE_OTP_KIND,
    subject: CONCEDE_DISPUTE_OTP_SUBJECT,
    logBody: CONCEDE_DISPUTE_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác nhận bạn chấp nhận yêu cầu của bên',
      'kia trong tranh chấp về một đợt giao của hợp đồng trên AgriContract.',
    ],
    outro: [
      'Khi bạn nhập mã, tranh chấp kết thúc theo yêu cầu của bên kia.',
      'Trước khi nhập mã, không có gì thay đổi.',
      '',
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không yêu cầu chấp nhận trong tranh chấp này,',
      'hãy bỏ qua email: không có gì thay đổi nếu không có mã.',
    ],
  },
  SETTLE_DISPUTE: {
    kind: SETTLE_DISPUTE_OTP_KIND,
    subject: SETTLE_DISPUTE_OTP_SUBJECT,
    logBody: SETTLE_DISPUTE_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác nhận số tiền thoả thuận bạn đã đề',
      'xuất hoặc chấp nhận trong tranh chấp về một đợt giao của hợp đồng',
      'trên AgriContract.',
    ],
    outro: [
      'Không có gì được ghi nhận trước khi bạn nhập mã. Đề xuất sau đó chờ',
      'bên kia trả lời; chấp nhận thì tranh chấp kết thúc theo số tiền đã',
      'thoả thuận.',
      '',
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không đề xuất hay chấp nhận thoả thuận nào, hãy',
      'bỏ qua email: không có gì thay đổi nếu không có mã.',
    ],
  },
  CONFIRM_MUTUAL_TERMINATION: {
    kind: CONFIRM_MUTUAL_TERMINATION_OTP_KIND,
    subject: CONFIRM_MUTUAL_TERMINATION_OTP_SUBJECT,
    logBody: CONFIRM_MUTUAL_TERMINATION_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác nhận bạn đồng ý chấm dứt hợp đồng',
      'theo đề nghị của bên kia trên AgriContract.',
    ],
    outro: [
      'Khi bạn nhập mã, hợp đồng chấm dứt theo thoả thuận: các đợt chưa tất',
      'toán dừng lại, tiền cọc còn lại hoàn về đúng chủ, tiền các đợt đã phong',
      'tỏa chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín. Việc',
      'này không làm lại được. Trước khi nhập mã, không có gì thay đổi.',
      '',
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không đồng ý chấm dứt hợp đồng này, hãy bỏ qua',
      'email: không có gì thay đổi nếu không có mã.',
    ],
  },
  TERMINATE_FOR_BREACH: {
    kind: TERMINATE_FOR_BREACH_OTP_KIND,
    subject: TERMINATE_FOR_BREACH_OTP_SUBJECT,
    logBody: TERMINATE_FOR_BREACH_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác nhận yêu cầu chấm dứt hợp đồng do',
      'bên kia vi phạm, theo quyết định đã có hiệu lực trên AgriContract.',
    ],
    outro: [
      'Khi bạn nhập mã, hợp đồng chấm dứt: bên vi phạm mất toàn bộ tiền cọc',
      'và chịu phạt theo hợp đồng, tiền cọc của bạn được hoàn, tiền các đợt',
      'đã phong tỏa chưa cân hoàn bên mua. Việc này không làm lại được.',
      'Trước khi nhập mã, không có gì thay đổi.',
      '',
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không yêu cầu chấm dứt hợp đồng này, hãy bỏ qua',
      'email: không có gì thay đổi nếu không có mã.',
    ],
  },
  VERIFY_EMAIL: {
    kind: VERIFY_EMAIL_OTP_KIND,
    subject: VERIFY_EMAIL_OTP_SUBJECT,
    logBody: VERIFY_EMAIL_OTP_LOG_BODY,
    intro: [
      'Dùng mã dùng một lần này để xác thực địa chỉ email của tài khoản',
      'AgriContract:',
    ],
    outro: [
      DO_NOT_SHARE,
      'hỏi mã này. Nếu bạn không đăng ký AgriContract, hãy bỏ qua email:',
      'địa chỉ không được xác thực nếu không có mã.',
    ],
  },
};

export interface RenderedEmail {
  subject: string;
  body: string;
}

/**
 * Subject without the code (subjects show in notifications and mail lists);
 * body with it, on a line of its own. The template follows `purpose`. A
 * contract code also names the contract and its fingerprint; a VERIFY_EMAIL
 * code has neither.
 *
 * Vietnamese text (D146) goes out as quoted-printable (the email adapter
 * forces it). The code, the contract id and the hash are ASCII on lines of
 * their own, short enough that no soft line break splits them in the raw
 * message.
 */
export function renderOtpEmail(request: OtpEmailRequest): RenderedEmail {
  const template = OTP_EMAIL_TEMPLATES[request.purpose];
  const expiresAt = new Date(request.expiresAt);
  const expires = `Hết hạn: ${vietnamInstant(expiresAt)}`;
  const details =
    request.purpose === 'VERIFY_EMAIL'
      ? [expires]
      : [
          `Hợp đồng: ${request.contractId}`,
          expires,
          '',
          'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
          'hiển thị trên màn hình là:',
          request.signedContentHash,
        ];
  return {
    subject: template.subject,
    body: [
      ...template.intro,
      '',
      request.otpCode,
      '',
      ...details,
      '',
      ...template.outro,
    ].join('\n'),
  };
}
