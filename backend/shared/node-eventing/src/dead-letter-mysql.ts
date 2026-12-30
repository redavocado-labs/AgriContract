import { randomUUID } from 'node:crypto';
import type {
  DeadLetterAction,
  DeadLetterFilter,
  DeadLetterStatus,
  DeadLetterStore,
  DeadLetterSummary,
  DeadMessage,
  StoredDeadLetter,
} from './dead-letter.js';
import type { MysqlConnectionLike } from './mysql.js';

type Row = Record<string, unknown>;

const SUMMARY = `d.dead_letter_id, d.queue, d.original_routing_key, d.event_id, d.event_type, d.correlation_id,
  d.occurred_at, d.status, d.failure_count, d.first_failed_at, d.last_failed_at, d.proposed_by, d.proposed_at,
  (SELECT a.reason FROM dead_letter_action a WHERE a.dead_letter_id = d.dead_letter_id AND a.reason IS NOT NULL
    ORDER BY a.id DESC LIMIT 1) AS last_reason`;

/** Tables of migrations/V2__create_dead_letter_tables.sql. The pool must use `timezone: 'Z'`. */
export class MysqlDeadLetterStore implements DeadLetterStore<MysqlConnectionLike> {
  async record(tx: MysqlConnectionLike, message: DeadMessage): Promise<{ deadLetterId: string; failedAgain: boolean }> {
    const deadLetterId = randomUUID();
    const [result] = await tx.query(
      `INSERT INTO dead_letter (dead_letter_id, queue, original_routing_key, event_id, event_type, correlation_id,
         occurred_at, body, properties, status, failure_count, first_failed_at, last_failed_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', 1, ?, ?)
       ON DUPLICATE KEY UPDATE status = IF(status = 'REPLAYED', 'OPEN', status),
         failure_count = failure_count + 1, last_failed_at = VALUES(last_failed_at)`,
      [
        deadLetterId,
        message.queue,
        message.originalRoutingKey,
        message.eventId,
        message.eventType,
        message.correlationId,
        message.occurredAt,
        message.body,
        JSON.stringify(message.properties),
        message.failedAt,
        message.failedAt,
      ],
    );
    if ((result as { affectedRows: number }).affectedRows === 1) return { deadLetterId, failedAgain: false };
    const [rows] = await tx.query('SELECT dead_letter_id FROM dead_letter WHERE queue = ? AND event_id = ?', [
      message.queue,
      message.eventId,
    ]);
    return { deadLetterId: (rows as Array<{ dead_letter_id: string }>)[0]!.dead_letter_id, failedAgain: true };
  }

  async page(
    tx: MysqlConnectionLike,
    filter: DeadLetterFilter,
    page: number,
    size: number,
  ): Promise<{ content: DeadLetterSummary[]; totalElements: number }> {
    const where = `WHERE (? IS NULL OR d.status = ?) AND (? IS NULL OR d.queue = ?)`;
    const values = [filter.status, filter.status, filter.queue, filter.queue];
    const [rows] = await tx.query(
      `SELECT ${SUMMARY} FROM dead_letter d ${where} ORDER BY d.last_failed_at DESC, d.dead_letter_id LIMIT ? OFFSET ?`,
      [...values, size, page * size],
    );
    const [counts] = await tx.query(`SELECT COUNT(*) AS n FROM dead_letter d ${where}`, values);
    return { content: (rows as Row[]).map(summaryOf), totalElements: countOf(counts) };
  }

  async lock(tx: MysqlConnectionLike, deadLetterId: string): Promise<StoredDeadLetter | null> {
    // Locked first, read after: a snapshot taken before the wait would miss what the lock's last holder committed.
    await tx.query('SELECT 1 FROM dead_letter WHERE dead_letter_id = ? FOR UPDATE', [deadLetterId]);
    const [rows] = await tx.query(
      `SELECT ${SUMMARY}, d.body, d.properties FROM dead_letter d WHERE d.dead_letter_id = ?`,
      [deadLetterId],
    );
    const row = (rows as Row[])[0];
    if (!row) return null;
    const { body, properties } = row;
    return {
      ...summaryOf(row),
      body: body as Buffer,
      // mysql2 returns JSON columns already parsed; other drivers may return a string.
      properties: (typeof properties === 'string' ? JSON.parse(properties) : properties) as Record<string, unknown>,
    };
  }

  async lockProposalsOf(
    tx: MysqlConnectionLike,
    userId: string,
  ): Promise<Array<Pick<DeadLetterSummary, 'deadLetterId' | 'eventId'>>> {
    const [rows] = await tx.query(
      `SELECT dead_letter_id, event_id FROM dead_letter WHERE status = 'PROPOSED' AND proposed_by = ? FOR UPDATE`,
      [userId],
    );
    return (rows as Row[]).map((row) => ({
      deadLetterId: row.dead_letter_id as string,
      eventId: row.event_id as string | null,
    }));
  }

  async setStatus(
    tx: MysqlConnectionLike,
    deadLetterId: string,
    status: DeadLetterStatus,
    proposedBy: string | null,
  ): Promise<void> {
    await tx.query(
      `UPDATE dead_letter SET status = ?, proposed_by = ?, proposed_at = IF(? IS NULL, NULL, UTC_TIMESTAMP(3))
        WHERE dead_letter_id = ?`,
      [status, proposedBy, proposedBy, deadLetterId],
    );
  }

  async addAction(tx: MysqlConnectionLike, action: DeadLetterAction): Promise<void> {
    await tx.query(
      `INSERT INTO dead_letter_action (dead_letter_id, action, event_id, actor_id, actor_role, reason, idempotency_key, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, UTC_TIMESTAMP(3))`,
      [
        action.deadLetterId,
        action.action,
        action.eventId,
        action.actorId,
        action.actorRole,
        action.reason,
        action.idempotencyKey,
      ],
    );
  }

  async actionByKey(
    tx: MysqlConnectionLike,
    deadLetterId: string,
    idempotencyKey: string,
  ): Promise<DeadLetterAction | null> {
    const [rows] = await tx.query(
      `SELECT action, event_id, actor_id, actor_role, reason FROM dead_letter_action
        WHERE dead_letter_id = ? AND idempotency_key = ?`,
      [deadLetterId, idempotencyKey],
    );
    const row = (rows as Row[])[0];
    if (!row) return null;
    return {
      deadLetterId,
      action: row.action as DeadLetterAction['action'],
      eventId: row.event_id as string | null,
      actorId: row.actor_id as string | null,
      actorRole: row.actor_role as string | null,
      reason: row.reason as string | null,
      idempotencyKey,
    };
  }

  async countWaiting(tx: MysqlConnectionLike): Promise<number> {
    const [rows] = await tx.query(`SELECT COUNT(*) AS n FROM dead_letter WHERE status IN ('OPEN', 'PROPOSED')`);
    return countOf(rows);
  }
}

const countOf = (rows: unknown): number => Number((rows as Array<{ n: number | string }>)[0]?.n ?? 0);

/** A DATETIME as ISO 8601 UTC: a Date, or "YYYY-MM-DD HH:MM:SS.mmm" from a pool with `dateStrings`. */
const isoOf = (value: unknown): string =>
  value instanceof Date ? value.toISOString() : `${String(value).replace(' ', 'T')}Z`;

function summaryOf(row: Row): DeadLetterSummary {
  return {
    deadLetterId: row.dead_letter_id as string,
    queue: row.queue as string,
    originalRoutingKey: row.original_routing_key as string,
    eventId: row.event_id as string | null,
    eventType: row.event_type as string | null,
    correlationId: row.correlation_id as string | null,
    occurredAt: row.occurred_at as string | null,
    status: row.status as DeadLetterStatus,
    failureCount: Number(row.failure_count),
    firstFailedAt: isoOf(row.first_failed_at),
    lastFailedAt: isoOf(row.last_failed_at),
    proposedBy: row.proposed_by as string | null,
    proposedAt: row.proposed_at === null ? null : isoOf(row.proposed_at),
    lastReason: row.last_reason as string | null,
  };
}
