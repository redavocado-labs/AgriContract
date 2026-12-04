/** The SmsPort of the synchronous OTP SMS endpoint (design §2.3, D141). */
export const SMS_PORT = Symbol('SMS_PORT');

export interface SmsMessage {
  /** International form without "+", e.g. 84912345678. */
  to: string;
  /** Plain text. */
  text: string;
}

/**
 * The only error an SmsPort rejects with. It carries a failure code such as
 * `MOCEAN_STATUS_1` or `TIMEOUT` and nothing else: provider texts can quote
 * the number, which must not reach the logs.
 */
export class SmsDeliveryError extends Error {
  constructor(readonly code: string) {
    super(`SMS delivery failed (${code})`);
    this.name = 'SmsDeliveryError';
  }
}

/** What the provider answered when it accepted a message; null when it named no id. */
export interface SmsReceipt {
  providerMessageId: string | null;
}

export interface SmsPort {
  /**
   * Resolves with the provider's receipt once the provider accepted the
   * message; rejects with SmsDeliveryError otherwise.
   */
  send(message: SmsMessage): Promise<SmsReceipt>;
}
