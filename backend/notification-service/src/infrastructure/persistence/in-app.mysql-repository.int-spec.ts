/**
 * Integration test on real MySQL with V1–V3 applied (npm run test:int, as CI
 * runs it): the in-app row is written in the log row's transaction, deduped
 * on (event, user, type), and read per user only (D147, design §11).
 */
import { randomUUID } from 'node:crypto';
import { createPool, type Pool, type RowDataPacket } from 'mysql2/promise';
import { FakeEmailPort, RecordingPush } from '../../../test/support/fakes';
import type { InAppNotification } from '../../application/in-app';
import { NotificationSender } from '../../application/notification-sender';
import { validate } from '../../config/env.validation';
import {
  NotificationChannel,
  NotificationLog,
} from '../../domain/notification-log';
import {
  MysqlInAppNotificationRepository,
  MysqlNotificationPreferenceRepository,
} from './in-app.mysql-repository';
import { MysqlNotificationLogRepository } from './notification-log.mysql-repository';

const db = validate({
  GATEWAY_INTERNAL_SECRET: 'it',
  SERVICE_INTERNAL_SECRET: 'it',
  ...process.env,
}).db;
const KIND = {
  eventType: 'notification.contract_activated_requested',
  notificationType: 'CONTRACT_ACTIVATED',
  templateVersion: 'contract-activated/v1',
};

describe('in-app notifications on real MySQL (V3)', () => {
  let pool: Pool;
  let logs: MysqlNotificationLogRepository;
  let inApp: MysqlInAppNotificationRepository;
  let prefs: MysqlNotificationPreferenceRepository;
  let user: string;
  let other: string;

  beforeAll(() => {
    pool = createPool({
      host: db.host,
      port: db.port,
      database: db.name,
      user: db.username,
      password: db.password,
      timezone: 'Z',
      connectionLimit: 4,
    });
    logs = new MysqlNotificationLogRepository(pool);
    inApp = new MysqlInAppNotificationRepository(pool);
    prefs = new MysqlNotificationPreferenceRepository(pool);
  });
  afterAll(() => pool.end());
  beforeEach(() => {
    user = randomUUID();
    other = randomUUID();
  });

  const log = (eventId: string, to = 'seller@it.test') =>
    NotificationLog.create(
      eventId,
      KIND,
      to,
      NotificationChannel.EMAIL,
      'S',
      'B',
      user,
    );
  const row = (eventId: string, userId = user): InAppNotification => ({
    notificationId: randomUUID(),
    recipientUserId: userId,
    notificationType: KIND.notificationType,
    eventId,
    contractId: randomUUID(),
    milestoneId: null,
    createdAt: new Date('2026-12-11T03:00:00.123Z'),
  });
  const status = async (eventId: string) =>
    (
      await pool.query<RowDataPacket[]>(
        'SELECT status FROM notification_logs WHERE event_id = ?',
        [eventId],
      )
    )[0][0]?.status as string | undefined;

  it('writes the in-app row with the PENDING claim, once: a retake or replay writes nothing', async () => {
    const eventId = randomUUID();
    expect(
      await logs.claimWithInApp(log(eventId), 45_000, row(eventId)),
    ).toEqual({
      result: 'CLAIMED',
      inAppCreated: true,
    });
    await logs.markFailed(log(eventId).key, 'EENVELOPE');
    expect(
      await logs.claimWithInApp(log(eventId), 45_000, row(eventId)),
    ).toEqual({
      result: 'CLAIMED',
      inAppCreated: false,
    });
    expect(await inApp.unreadCount(user)).toBe(1);
  });

  it('keeps nothing of the in-app row when the log insert is the duplicate', async () => {
    const eventId = randomUUID();
    await logs.claim(log(eventId), 45_000);
    await logs.claimWithInApp(log(eventId), 0, row(eventId));
    // The stale-claim retake is not an insert: no in-app row from it.
    expect(await inApp.unreadCount(user)).toBe(0);
  });

  it('records a skipped email with its in-app row; a skipped row is final for the claim', async () => {
    const eventId = randomUUID();
    expect(await logs.recordSkipped(log(eventId), row(eventId))).toBe(true);
    expect(await status(eventId)).toBe('SKIPPED_BY_PREFERENCE');
    expect(await logs.recordSkipped(log(eventId), row(eventId))).toBe(false);
    expect(
      await logs.claimWithInApp(log(eventId), 45_000, row(eventId)),
    ).toEqual({
      result: 'ALREADY_SENT',
      inAppCreated: false,
    });
    expect(await inApp.unreadCount(user)).toBe(1);
  });

  it("pages newest first, per user only; mark read ignores other users' ids", async () => {
    const [e1, e2, e3] = [randomUUID(), randomUUID(), randomUUID()];
    const older = { ...row(e1), createdAt: new Date('2026-12-10T00:00:00Z') };
    const theirs = row(e3, other);
    await logs.claimWithInApp(log(e1), 45_000, older);
    await logs.claimWithInApp(log(e2), 45_000, row(e2));
    await logs.claimWithInApp(log(e3, 'other@it.test'), 45_000, theirs);

    const page = await inApp.page(user, false, 0, 1);
    expect(page.totalElements).toBe(2);
    expect(page.content.map((n) => n.eventId)).toEqual([e2]);
    expect(page.content[0].createdAt.toISOString()).toBe(
      '2026-12-11T03:00:00.123Z',
    );

    await inApp.markRead(user, [older.notificationId, theirs.notificationId]);
    expect(await inApp.unreadCount(user)).toBe(1);
    expect(await inApp.unreadCount(other)).toBe(1);
    expect(
      (await inApp.page(user, true, 0, 10)).content.map((n) => n.eventId),
    ).toEqual([e2]);

    await inApp.markRead(user, null);
    expect(await inApp.unreadCount(user)).toBe(0);
    expect(await inApp.unreadCount(other)).toBe(1);
  });

  it("lists by the command's occurredAt, not by consume order (§11.3)", async () => {
    const sender = new NotificationSender(logs, new FakeEmailPort(), {
      inApp: {
        notifications: inApp,
        preferences: prefs,
        push: new RecordingPush(),
      },
    });
    const send = (eventId: string, occurredAt: string) =>
      sender.send(
        { eventId, occurredAt },
        KIND,
        'seller@it.test',
        'S',
        'B',
        user,
      );
    const [recent, late] = [randomUUID(), randomUUID()];
    await send(recent, '2026-12-11T03:05:00.000Z');
    // Consumed after `recent`, as after an outage, but it happened earlier.
    await send(late, '2026-12-01T01:00:00.000Z');

    const page = await inApp.page(user, false, 0, 10);
    expect(page.content.map((n) => n.eventId)).toEqual([recent, late]);
    expect(page.content[1].createdAt.toISOString()).toBe(
      '2026-12-01T01:00:00.000Z',
    );
  });

  it('stores email preferences per user, replacing them on save', async () => {
    expect(await prefs.find(user)).toBeNull();
    const p = { contract: false, delivery: true, dispute: true, money: false };
    await prefs.save(user, p);
    await prefs.save(user, { ...p, money: true });
    expect(await prefs.find(user)).toEqual({ ...p, money: true });
  });
});
