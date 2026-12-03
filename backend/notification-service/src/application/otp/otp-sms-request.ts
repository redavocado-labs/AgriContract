/*
 * OtpSmsRequest of contracts/openapi/golden-flow-api.yaml
 * (POST /internal/v1/notifications/otp-sms, D141). The contract test
 * (test/contract/otp-sms-request.contract.spec.ts) checks these fields and
 * verdicts against the schema itself.
 */

/** VERIFY_PHONE when the profile is completed, RECOVER_ACCOUNT when the email is lost (user-service §14). */
export const OTP_SMS_PURPOSES = ['VERIFY_PHONE', 'RECOVER_ACCOUNT'] as const;
export type OtpSmsPurpose = (typeof OTP_SMS_PURPOSES)[number];

export interface OtpSmsRequest {
  /** The caller's otpId; deduplicates repeated calls (notification_logs.event_id). */
  requestId: string;
  recipientUserId: string;
  /** International form without "+", e.g. 84912345678. */
  recipientPhone: string;
  /** Rendered into the SMS only; never stored or logged. */
  otpCode: string;
  /** UTC instant, as sent by the caller. */
  expiresAt: string;
  purpose: OtpSmsPurpose;
}

/** Every field the contract declares, all required. */
export const OTP_SMS_REQUEST_FIELDS = [
  'requestId',
  'recipientUserId',
  'recipientPhone',
  'otpCode',
  'expiresAt',
  'purpose',
] as const satisfies readonly (keyof OtpSmsRequest)[];

/**
 * The request does not match the contract. The message names fields only,
 * never their values: the body carries an OTP and a phone number.
 */
export class OtpSmsRequestInvalidError extends Error {
  constructor(readonly problems: readonly string[]) {
    super(`Invalid OTP SMS request: ${problems.join('; ')}`);
    this.name = 'OtpSmsRequestInvalidError';
  }
}

const PHONE = /^84[0-9]{9,10}$/;
const OTP_CODE = /^[0-9]{6}$/;
const DATE_TIME =
  /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/i;
/*
 * Stricter than the contract, which only says "string", as for the OTP email:
 * requestId goes into event_id, VARCHAR(36), and into log lines;
 * recipientUserId into recipient_user_id, VARCHAR(255).
 */
const REQUEST_ID = /^[A-Za-z0-9._:-]{1,36}$/;
const MAX_ID_LENGTH = 255;

const VALID: Record<(typeof OTP_SMS_REQUEST_FIELDS)[number], (v: string) => boolean> =
  {
    requestId: (s) => REQUEST_ID.test(s),
    recipientUserId: (s) => s.length > 0 && s.length <= MAX_ID_LENGTH,
    recipientPhone: (s) => PHONE.test(s),
    otpCode: (s) => OTP_CODE.test(s),
    expiresAt: (s) => DATE_TIME.test(s) && !Number.isNaN(Date.parse(s)),
    purpose: (s) => (OTP_SMS_PURPOSES as readonly string[]).includes(s),
  };

/** Validates an already JSON-parsed body against the contract; throws OtpSmsRequestInvalidError. */
export function parseOtpSmsRequest(body: unknown): OtpSmsRequest {
  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    throw new OtpSmsRequestInvalidError(['body must be a JSON object']);
  }
  const value = body as Record<string, unknown>;
  const problems: string[] = [];

  const unknownCount = Object.keys(value).filter(
    (key) => !(OTP_SMS_REQUEST_FIELDS as readonly string[]).includes(key),
  ).length;
  if (unknownCount > 0) problems.push(`${unknownCount} unexpected field(s)`);

  for (const field of OTP_SMS_REQUEST_FIELDS) {
    const raw = value[field];
    if (raw === undefined) problems.push(`${field} is required`);
    else if (typeof raw !== 'string' || !VALID[field](raw))
      problems.push(`${field} is invalid`);
  }

  if (problems.length > 0) throw new OtpSmsRequestInvalidError(problems);
  return Object.fromEntries(
    OTP_SMS_REQUEST_FIELDS.map((field) => [field, value[field]]),
  ) as unknown as OtpSmsRequest;
}
