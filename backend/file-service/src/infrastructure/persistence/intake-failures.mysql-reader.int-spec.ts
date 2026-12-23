import { randomUUID } from 'node:crypto';
import { createPool, type Pool } from 'mysql2/promise';
import { validate } from '../../config/env.validation';
import { IntakeFailuresMysqlReader } from './intake-failures.mysql-reader';

/** listEmailIntakeFailures' query on the real email_intake_failure (V4). */
describe('IntakeFailuresMysqlReader on MySQL', () => {
  let pool: Pool;
  const older = randomUUID();
  const newer = randomUUID();

  beforeAll(async () => {
    const { db } = validate({
      SERVICE_INTERNAL_SECRET: 'it',
      GATEWAY_INTERNAL_SECRET: 'it',
      ...process.env,
    });
    pool = createPool({
      host: db.host,
      port: db.port,
      database: db.name,
      user: db.username,
      password: db.password,
      timezone: 'Z',
    });
    // Late in TIMESTAMP's range (it ends in 2038), so these two are the newest rows whatever other specs wrote.
    await pool.query(
      `INSERT INTO email_intake_failure (failure_id, source_mailbox, failure_reason, detected_at)
       VALUES (?, 'INBOX', 'it: older', '2037-01-01 00:00:00'), (?, 'INBOX', 'it: newer', '2037-01-02 03:04:05')`,
      [older, newer],
    );
  });

  afterAll(async () => {
    await pool.query(
      'DELETE FROM email_intake_failure WHERE failure_id IN (?, ?)',
      [older, newer],
    );
    await pool.end();
  });

  it('pages newest first, with the detection time in UTC', async () => {
    const reader = new IntakeFailuresMysqlReader(pool);
    const first = await reader.page(0, 1);
    const second = await reader.page(1, 1);

    expect(first.content).toEqual([
      {
        id: newer,
        senderDomain: null,
        subject: null,
        attachmentName: null,
        reason: 'it: newer',
        receivedAt: '2037-01-02T03:04:05.000Z',
      },
    ]);
    expect(second.content[0].id).toBe(older);
    expect(first.totalElements).toBeGreaterThanOrEqual(2);
  });
});
