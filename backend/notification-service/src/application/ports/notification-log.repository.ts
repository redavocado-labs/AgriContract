import type {
  NotificationKey,
  NotificationLog,
} from '../../domain/notification-log';
import type { InAppNotification } from '../in-app';

export const NOTIFICATION_LOG_REPOSITORY = Symbol(
  'NOTIFICATION_LOG_REPOSITORY',
);

/**
 * Outcome of claiming the send of one email (one event, one recipient, one
 * notification type):
 * - CLAIMED: this delivery may send now;
 * - ALREADY_SENT: the email went out before, nothing to do;
 * - IN_PROGRESS: another delivery claimed it less than a lease ago and may
 *   still be sending.
 */
export type ClaimResult = 'CLAIMED' | 'ALREADY_SENT' | 'IN_PROGRESS';

/** claimWithInApp: the claim, and whether this call wrote the in-app row. */
export interface InAppClaim {
  result: ClaimResult;
  inAppCreated: boolean;
}

export interface NotificationLogRepository {
  /**
   * Atomically takes the right to send `log` for its NotificationKey: inserts
   * it as PENDING, or turns an existing FAILED row, or a PENDING row older
   * than `leaseMs`, back to a fresh PENDING. At most one concurrent caller
   * gets CLAIMED. No transaction is held afterwards (the send happens outside).
   * A retake also replaces what the previous attempt recorded
   * (`templateVersion`, `subject`, `body`, `recipientUserId`) with `log`'s
   * values: the caller sends the email it rendered now, and
   * `template_version` is the evidence of what was sent (design §3.1).
   *
   * Also ALREADY_SENT when a row written before migration V2 (recipient
   * `legacy:<email>`, type LEGACY_P1) shows the same event already SENT to
   * the same recipient, so a redelivery across the V2 deploy sends nothing
   * twice.
   */
  claim(log: NotificationLog, leaseMs: number): Promise<ClaimResult>;

  /**
   * claim(), and when the claim inserts the log row (the first delivery of
   * this email), `inApp` in the same transaction (design §11.1). A row
   * already there for (event, user, type) is not written again
   * (`inAppCreated` false), so a replay pushes nothing twice. Also
   * ALREADY_SENT when the row is SKIPPED_BY_PREFERENCE: that decision is final.
   */
  claimWithInApp(
    log: NotificationLog,
    leaseMs: number,
    inApp: InAppNotification | null,
  ): Promise<InAppClaim>;

  /**
   * Records `log` as SKIPPED_BY_PREFERENCE, and `inApp` in the same
   * transaction (design §11.4: the bell does not depend on email
   * preferences). Does nothing when the log row already exists, whatever its
   * status. Whether this call wrote the in-app row.
   */
  recordSkipped(
    log: NotificationLog,
    inApp: InAppNotification | null,
  ): Promise<boolean>;

  /**
   * Keeps a claim alive while its email is being sent: moves `updated_at` of
   * the PENDING row to now (database clock), so the claim stays younger than
   * the lease. Does nothing once the row is SENT or FAILED.
   */
  heartbeat(key: NotificationKey): Promise<void>;

  /**
   * Records the claimed email as SENT, with `sent_at` on the database clock
   * and the provider's id of the accepted message — the log keeps both
   * (design §8). `providerMessageId` is null when the provider named none;
   * the row is SENT either way, because the provider accepting the email is
   * what makes it sent.
   */
  markSent(
    key: NotificationKey,
    providerMessageId: string | null,
  ): Promise<void>;

  /**
   * Records the claimed email as FAILED and counts the failure (retry_count + 1).
   * `failureReason` is a failure code only, never a provider or driver text,
   * an address, a secret or an OTP (design §3.1).
   */
  markFailed(key: NotificationKey, failureReason: string): Promise<void>;

  /**
   * Whether the email of `key` is already SENT. A read, not a claim: a
   * caller uses it to skip work before sending (reading an attachment), and
   * still claims before it sends, so a race only costs that work.
   */
  isSent(key: NotificationKey): Promise<boolean>;
}
