import { Inject, Injectable } from '@nestjs/common';
import { isDuplicateKey } from '@agricontract/eventing';
import type {
  Pool,
  PoolConnection,
  ResultSetHeader,
  RowDataPacket,
} from 'mysql2/promise';
import type { InAppNotification } from '../../application/in-app';
import type {
  ClaimResult,
  InAppClaim,
  NotificationLogRepository,
} from '../../application/ports/notification-log.repository';
import type {
  NotificationKey,
  NotificationLog,
} from '../../domain/notification-log';
import { MYSQL_POOL } from './mysql.provider';

/** Recipient prefix and notification type that migration V2 gave every row written before it. */
export const LEGACY_RECIPIENT_PREFIX = 'legacy:';
export const LEGACY_NOTIFICATION_TYPE = 'LEGACY_P1';

/** Width of `provider_message_id` (V2). */
export const PROVIDER_MESSAGE_ID_MAX = 255;

/**
 * The provider's id as the column can hold it: a longer one is recorded as
 * NULL. markSent runs after the provider already accepted the email, so an
 * UPDATE the server refuses (ER_DATA_TOO_LONG under strict SQL mode) would
 * leave the row PENDING and send that email a second time once the claim
 * lease ends. Null is also better than a truncated id, which would match no
 * bounce while looking like it should.
 */
export const storableProviderMessageId = (id: string | null): string | null =>
  id !== null && id.length <= PROVIDER_MESSAGE_ID_MAX ? id : null;

/** The row of one email: the columns of uq_event_recipient_type. */
const BY_KEY = 'event_id = ? AND recipient_email = ? AND notification_type = ?';
const keyParams = (key: NotificationKey) => [
  key.eventId,
  key.recipientEmail,
  key.notificationType,
];

/**
 * `notification_logs` (schema V2). One row per email, unique by
 * `(event_id, recipient_email, notification_type)`. `user_id` still receives
 * the recipient email, as before V2; `recipient_user_id` holds the platform id
 * of the recipient when the sender knows it (null otherwise), and
 * `template_version` the template that rendered the mail.
 * `provider_message_id` holds the id the mail provider gave the accepted
 * message, written with `sent_at` (design §8).
 * `updated_at` doubles as the claim timestamp; all timestamps come from the
 * database clock in UTC (UTC_TIMESTAMP), so the lease does not depend on the
 * app host clock.
 */
@Injectable()
export class MysqlNotificationLogRepository implements NotificationLogRepository {
  constructor(@Inject(MYSQL_POOL) private readonly pool: Pool) {}

  async claim(log: NotificationLog, leaseMs: number): Promise<ClaimResult> {
    return (await this.claimWithInApp(log, leaseMs, null)).result;
  }

  async claimWithInApp(
    log: NotificationLog,
    leaseMs: number,
    inApp: InAppNotification | null,
  ): Promise<InAppClaim> {
    const done = (result: ClaimResult): InAppClaim => ({
      result,
      inAppCreated: false,
    });
    if (await this.sentBeforeV2(log)) return done('ALREADY_SENT');
    const inserted = await this.insertWithInApp(log, 'PENDING', inApp);
    if (inserted !== null) {
      return { result: 'CLAIMED', inAppCreated: inserted };
    }

    // The row exists. Retake it only if FAILED or if its PENDING claim is stale;
    // the row lock makes this check-and-set atomic between concurrent callers.
    // The retake also overwrites what the first attempt rendered: this delivery
    // sends the email it rendered now, so template_version (the evidence of what
    // was sent, design §3.1), subject, body and recipient_user_id must describe
    // this attempt and not the one that failed before a template change. Only a
    // SENT row can carry a provider_message_id, and a SENT row is never retaken,
    // so clearing it here only keeps that true of every PENDING row.
    const [result] = await this.pool.query<ResultSetHeader>(
      `UPDATE notification_logs
          SET status = 'PENDING', updated_at = UTC_TIMESTAMP(6),
              provider_message_id = NULL,
              recipient_user_id = ?, subject = ?, body = ?, template_version = ?
        WHERE ${BY_KEY}
          AND (status = 'FAILED'
               OR (status = 'PENDING'
                   AND updated_at < UTC_TIMESTAMP(6) - INTERVAL ? MICROSECOND))`,
      [
        log.recipientUserId,
        log.subject,
        log.body,
        log.templateVersion,
        ...keyParams(log.key),
        leaseMs * 1000,
      ],
    );
    if (result.affectedRows === 1) return done('CLAIMED');

    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT status FROM notification_logs WHERE ${BY_KEY}`,
      keyParams(log.key),
    );
    // A skipped email is decided too (design §11.4): never sent later.
    const status = rows[0]?.status as string | undefined;
    return done(
      status === 'SENT' || status === 'SKIPPED_BY_PREFERENCE'
        ? 'ALREADY_SENT'
        : 'IN_PROGRESS',
    );
  }

  async recordSkipped(
    log: NotificationLog,
    inApp: InAppNotification | null,
  ): Promise<boolean> {
    return (
      (await this.insertWithInApp(log, 'SKIPPED_BY_PREFERENCE', inApp)) === true
    );
  }

  async isSent(key: NotificationKey): Promise<boolean> {
    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT 1 FROM notification_logs WHERE ${BY_KEY} AND status = 'SENT'`,
      keyParams(key),
    );
    return rows.length > 0;
  }

  async heartbeat(key: NotificationKey): Promise<void> {
    await this.pool.query(
      `UPDATE notification_logs
          SET updated_at = UTC_TIMESTAMP(6)
        WHERE ${BY_KEY} AND status = 'PENDING'`,
      keyParams(key),
    );
  }

  async markSent(
    key: NotificationKey,
    providerMessageId: string | null,
  ): Promise<void> {
    await this.pool.query(
      `UPDATE notification_logs
          SET status = 'SENT', provider_message_id = ?,
              sent_at = UTC_TIMESTAMP(6), updated_at = UTC_TIMESTAMP(6)
        WHERE ${BY_KEY}`,
      [storableProviderMessageId(providerMessageId), ...keyParams(key)],
    );
  }

  async markFailed(key: NotificationKey, failureReason: string): Promise<void> {
    await this.pool.query(
      `UPDATE notification_logs
          SET status = 'FAILED', retry_count = retry_count + 1, failure_reason = ?,
              updated_at = UTC_TIMESTAMP(6)
        WHERE ${BY_KEY}`,
      [failureReason, ...keyParams(key)],
    );
  }

  /**
   * Whether a row written before V2 shows this event already SENT to this
   * recipient. V2 moved those rows to recipient `legacy:<email>` and type
   * LEGACY_P1 (Phase 1 sent one email per event and recipient), and nothing
   * writes them any more, so reading them races with no one. Looked up on
   * uq_event_recipient_type.
   */
  private async sentBeforeV2(log: NotificationLog): Promise<boolean> {
    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT 1 FROM notification_logs
        WHERE ${BY_KEY} AND status = 'SENT'`,
      [
        log.eventId,
        LEGACY_RECIPIENT_PREFIX + log.recipientEmail,
        LEGACY_NOTIFICATION_TYPE,
      ],
    );
    return rows.length > 0;
  }

  /**
   * Inserts the log with `status`, and `inApp` in the same transaction
   * (design §11.1). Null when the log row already exists (nothing written);
   * otherwise whether the in-app row is new: an existing one for the same
   * (event, user, type) is kept.
   */
  private async insertWithInApp(
    log: NotificationLog,
    status: 'PENDING' | 'SKIPPED_BY_PREFERENCE',
    inApp: InAppNotification | null,
  ): Promise<boolean | null> {
    const conn = await this.pool.getConnection();
    try {
      await conn.beginTransaction();
      if (!(await insertLog(conn, log, status))) {
        await conn.rollback();
        return null;
      }
      const created = inApp !== null && (await insertInApp(conn, inApp));
      await conn.commit();
      return created;
    } catch (err) {
      await conn.rollback().catch(() => undefined);
      throw err;
    } finally {
      conn.release();
    }
  }
}

/** False when the log key already exists. */
async function insertLog(
  conn: PoolConnection,
  log: NotificationLog,
  status: string,
): Promise<boolean> {
  try {
    await conn.query(
      `INSERT INTO notification_logs
         (notification_id, event_id, event_type, notification_type, user_id, recipient_user_id,
          recipient_email, channel, subject, body, template_version, status, retry_count,
          created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))`,
      [
        log.notificationId,
        log.eventId,
        log.eventType,
        log.notificationType,
        log.recipientEmail,
        log.recipientUserId,
        log.recipientEmail,
        log.channel,
        log.subject,
        log.body,
        log.templateVersion,
        status,
      ],
    );
    return true;
  } catch (err) {
    if (isDuplicateKey(err)) return false;
    throw err;
  }
}

/** False when (event, user, type) already has its row (uq_in_app_event_user_type). */
async function insertInApp(
  conn: PoolConnection,
  row: InAppNotification,
): Promise<boolean> {
  try {
    await conn.query(
      `INSERT INTO in_app_notification
         (notification_id, recipient_user_id, notification_type, event_id,
          contract_id, milestone_id, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [
        row.notificationId,
        row.recipientUserId,
        row.notificationType,
        row.eventId,
        row.contractId,
        row.milestoneId,
        row.createdAt,
      ],
    );
    return true;
  } catch (err) {
    if (isDuplicateKey(err)) return false;
    throw err;
  }
}
