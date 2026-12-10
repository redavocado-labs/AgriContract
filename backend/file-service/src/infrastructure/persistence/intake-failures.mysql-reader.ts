import type { Pool, RowDataPacket } from 'mysql2/promise';
import type {
  IntakeFailureReader,
  IntakeFailureRow,
} from '../../application/ports/intake-failures.port';

/** IntakeFailureReader on email_intake_failure (V4). */
export class IntakeFailuresMysqlReader implements IntakeFailureReader {
  constructor(private readonly pool: Pool) {}

  async page(
    page: number,
    size: number,
  ): Promise<{ content: IntakeFailureRow[]; totalElements: number }> {
    const [rows] = await this.pool.query<RowDataPacket[]>(
      `SELECT failure_id, failure_reason, detected_at FROM email_intake_failure
        ORDER BY detected_at DESC, failure_id DESC LIMIT ? OFFSET ?`,
      [size, page * size],
    );
    const [count] = await this.pool.query<RowDataPacket[]>(
      'SELECT COUNT(*) AS n FROM email_intake_failure',
    );
    return {
      content: rows.map((r) => ({
        id: r.failure_id as string,
        senderDomain: null,
        subject: null,
        attachmentName: null,
        reason: r.failure_reason as string,
        receivedAt: new Date(r.detected_at as string | Date).toISOString(),
      })),
      totalElements: Number(count[0].n),
    };
  }
}
