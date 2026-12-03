import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  LOCK_EMAIL,
  LOCK_USER_ID,
  lockCommand,
} from '../../../test/support/commands';
import type { UserLockChangedRequestedCommand } from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyUserLockChangedUseCase,
  userLockChangedBody,
} from './notify-user-lock-changed.use-case';

const KIND = COMMAND_KINDS.userLockChanged;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyUserLockChangedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const unlocked = (): UserLockChangedRequestedCommand => ({
  ...lockCommand(),
  action: 'UNLOCKED',
  effectiveUntil: null,
  reasonCode: 'EARLY_UNLOCK_APPROVED',
});

const stillLocked = (): UserLockChangedRequestedCommand => ({
  ...unlocked(),
  effectiveUntil: '2026-11-20T00:00:00Z',
});

describe('NotifyUserLockChangedUseCase', () => {
  it.each([
    ['a lock', lockCommand(), 'Tài khoản của bạn bị khoá'],
    ['an unlock', unlocked(), 'Tài khoản của bạn đã được mở khoá'],
    [
      'an unlock with another lock on',
      stillLocked(),
      'Một lệnh khoá tài khoản của bạn đã được gỡ',
    ],
  ])(
    'emails the user %s, with what happened in the subject',
    async (_c, command, subject) => {
      const { email, useCase } = setup();

      await useCase.execute(command);

      expect(email.sent.map((m) => m.to)).toEqual([LOCK_EMAIL]);
      expect(email.sent[0].subject).toBe(`[AgriContract] ${subject}`);
    },
  );

  it('records the row with its type, template version and platform id', async () => {
    const { logs, useCase } = setup();
    const command = lockCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: LOCK_EMAIL,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.user_lock_changed_requested',
      notificationType: 'USER_LOCK_CHANGED',
      templateVersion: 'user-lock-changed/v2',
      recipientUserId: LOCK_USER_ID,
    });
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(lockCommand());
    await useCase.execute(lockCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(LOCK_EMAIL);

    await expect(useCase.execute(lockCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(lockCommand());
    expect(email.sent).toHaveLength(1);
  });
});

describe('userLockChangedBody (user-lock-changed/v2)', () => {
  it('tells a locked user until when, what the lock stops, and the code', () => {
    expect(userLockChangedBody(lockCommand())).toBe(
      [
        'Tài khoản AgriContract của bạn bị khoá đến:',
        '11/12/2026 11:00:00 (giờ Việt Nam)',
        '',
        'Trong thời gian bị khoá, bạn không thể đăng bán, tạo chào giá hay ký',
        'hợp đồng.',
        '',
        'Mã lý do: STRATEGIC_ABANDONMENT',
        '',
      ].join('\n'),
    );
  });

  it('tells an unlocked user no lock is left', () => {
    expect(userLockChangedBody(unlocked())).toBe(
      [
        'Lệnh khoá tài khoản AgriContract của bạn đã được gỡ và không còn lệnh',
        'khoá nào khác: bạn có thể đăng bán, tạo chào giá và ký hợp đồng trở',
        'lại.',
        '',
        'Mã lý do: EARLY_UNLOCK_APPROVED',
        '',
      ].join('\n'),
    );
  });

  it('does not call it unlocked when another lock still applies', () => {
    const body = userLockChangedBody(stillLocked());

    expect(body).toBe(
      [
        'Một lệnh khoá tài khoản AgriContract của bạn đã được gỡ, nhưng vẫn còn',
        'lệnh khoá khác, nên tài khoản vẫn bị khoá đến:',
        '20/11/2026 07:00:00 (giờ Việt Nam)',
        '',
        'Trong thời gian bị khoá, bạn không thể đăng bán, tạo chào giá hay ký',
        'hợp đồng.',
        '',
        'Mã lý do: EARLY_UNLOCK_APPROVED',
        '',
      ].join('\n'),
    );
    expect(body).not.toContain('không còn lệnh');
  });

  it('words a lock sent without an end, which user-service never sends', () => {
    const body = userLockChangedBody({
      ...lockCommand(),
      effectiveUntil: null,
    });

    expect(body).toMatch(/^Tài khoản AgriContract của bạn đã bị khoá\.\n/);
    expect(body).not.toContain('đến:');
  });

  it.each(['', '  '])('says no code was given for %p', (reasonCode) => {
    expect(userLockChangedBody({ ...lockCommand(), reasonCode })).toContain(
      'Mã lý do: (không nêu)',
    );
  });

  it('converts an instant sent with an offset', () => {
    expect(
      userLockChangedBody({
        ...lockCommand(),
        effectiveUntil: '2026-12-11T11:00:00+07:00',
      }),
    ).toContain('11/12/2026 11:00:00 (giờ Việt Nam)');
  });

  it.each([
    ['a lock', lockCommand()],
    ['an unlock', unlocked()],
    ['an unlock with another lock on', stillLocked()],
  ])('keeps every line of %s within 76 characters', (_c, command) => {
    for (const line of userLockChangedBody(command).split('\n')) {
      expect(line.length).toBeLessThanOrEqual(76);
    }
  });
});
