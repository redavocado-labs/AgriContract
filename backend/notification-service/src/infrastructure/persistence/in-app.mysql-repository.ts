import { Inject, Injectable } from '@nestjs/common';
import type { Pool, RowDataPacket } from 'mysql2/promise';
import type { EmailPreferences } from '../../application/in-app';
import type {
  InAppNotificationRepository,
  NotificationPreferenceRepository,
  StoredInAppNotification,
} from '../../application/ports/in-app.port';
import { MYSQL_POOL } from './mysql.provider';

/** `in_app_notification` (V3). Every query is bound to one recipient. */
@Injectable()
export class MysqlInAppNotificationRepository implements InAppNotificationRepository {
  constructor(@Inject(MYSQL_POOL) private readonly pool: Pool) {}

  async page(
    userId: string,
    unreadOnly: boolean,
    page: number,
    size: number,
  ): Promise<{ content: StoredInAppNotification[]; totalElements: number }> {
    const where = `recipient_user_id = ?${unreadOnly ? ' AND read_at IS NULL' : ''}`;
    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT notification_id, recipient_user_id, notification_type, event_id,
              contract_id, milestone_id, created_at, read_at
         FROM in_app_notification
        WHERE ${where}
        ORDER BY created_at DESC, notification_id DESC
        LIMIT ? OFFSET ?`,
      [userId, size, page * size],
    );
    const [[count]] = await this.pool.query<RowDataPacket[]>(
      `SELECT COUNT(*) AS n FROM in_app_notification WHERE ${where}`,
      [userId],
    );
    return {
      content: rows.map((r) => ({
        notificationId: r.notification_id as string,
        recipientUserId: r.recipient_user_id as string,
        notificationType: r.notification_type as string,
        eventId: r.event_id as string,
        contractId: r.contract_id as string | null,
        milestoneId: r.milestone_id as string | null,
        createdAt: r.created_at as Date,
        readAt: r.read_at as Date | null,
      })),
      totalElements: Number(count.n),
    };
  }

  async unreadCount(userId: string): Promise<number> {
    const [[row]] = await this.pool.query<RowDataPacket[]>(
      `SELECT COUNT(*) AS n FROM in_app_notification
        WHERE recipient_user_id = ? AND read_at IS NULL`,
      [userId],
    );
    return Number(row.n);
  }

  async markRead(userId: string, ids: string[] | null): Promise<void> {
    if (ids !== null && ids.length === 0) return;
    await this.pool.query(
      `UPDATE in_app_notification SET read_at = UTC_TIMESTAMP(6)
        WHERE recipient_user_id = ? AND read_at IS NULL
          ${ids === null ? '' : 'AND notification_id IN (?)'}`,
      ids === null ? [userId] : [userId, ids],
    );
  }
}

/** `notification_preference` (V3). */
@Injectable()
export class MysqlNotificationPreferenceRepository implements NotificationPreferenceRepository {
  constructor(@Inject(MYSQL_POOL) private readonly pool: Pool) {}

  async find(userId: string): Promise<EmailPreferences | null> {
    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT email_contract, email_delivery, email_dispute, email_money
         FROM notification_preference WHERE user_id = ?`,
      [userId],
    );
    const row = rows[0];
    if (!row) return null;
    return {
      contract: Boolean(row.email_contract),
      delivery: Boolean(row.email_delivery),
      dispute: Boolean(row.email_dispute),
      money: Boolean(row.email_money),
    };
  }

  async save(userId: string, p: EmailPreferences): Promise<void> {
    await this.pool.query(
      `INSERT INTO notification_preference
         (user_id, email_contract, email_delivery, email_dispute, email_money, updated_at)
       VALUES (?, ?, ?, ?, ?, UTC_TIMESTAMP(6))
       ON DUPLICATE KEY UPDATE
         email_contract = VALUES(email_contract), email_delivery = VALUES(email_delivery),
         email_dispute = VALUES(email_dispute), email_money = VALUES(email_money),
         updated_at = VALUES(updated_at)`,
      [userId, p.contract, p.delivery, p.dispute, p.money],
    );
  }
}
