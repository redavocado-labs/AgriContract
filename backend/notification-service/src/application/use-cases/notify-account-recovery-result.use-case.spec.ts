import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
  InMemoryPreferences,
  RecordingPush,
} from '../../../test/support/fakes';
import {
  RECOVERY_RESULT_EMAIL,
  recoveryResultCommand,
} from '../../../test/support/commands';
import { RECOVERY_RESULTS } from '../commands';
import { IN_APP_TYPES } from '../in-app';
import { NotificationSender } from '../notification-sender';
import { NotifyAccountRecoveryResultUseCase } from './notify-account-recovery-result.use-case';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const push = new RecordingPush();
  const sender = new NotificationSender(logs, email, {
    inApp: {
      notifications: logs.inApp,
      preferences: new InMemoryPreferences(),
      push,
    },
  });
  return {
    logs,
    email,
    push,
    useCase: new NotifyAccountRecoveryResultUseCase(sender),
  };
}

describe('NotifyAccountRecoveryResultUseCase (account-recovery-result/v1)', () => {
  it('COMPLETED: the account is back, set a new password with "Quên mật khẩu"', async () => {
    const { email, useCase } = setup();

    await useCase.execute(recoveryResultCommand());

    expect(email.sent).toEqual([
      {
        to: RECOVERY_RESULT_EMAIL,
        subject: '[AgriContract] Tài khoản của bạn đã được khôi phục',
        body: [
          'Tài khoản AgriContract của bạn đã được khôi phục. Từ nay bạn đăng nhập',
          'bằng email này.',
          '',
          'Mật khẩu cũ không còn dùng được. Để đặt mật khẩu mới, hãy bấm',
          '"Quên mật khẩu" ở trang đăng nhập AgriContract và nhập email này.',
          '',
        ].join('\n'),
      },
    ]);
  });

  it('REJECTED: how to send a new request, with no reason and nothing about an account existing', async () => {
    const { email, useCase } = setup();

    await useCase.execute({ ...recoveryResultCommand(), result: 'REJECTED' });

    expect(email.sent).toEqual([
      {
        to: RECOVERY_RESULT_EMAIL,
        subject:
          '[AgriContract] Yêu cầu khôi phục tài khoản không được chấp nhận',
        body: [
          'Yêu cầu khôi phục tài khoản bằng giấy tờ mà bạn gửi tới AgriContract',
          'không được chấp nhận.',
          '',
          'Bạn có thể gửi yêu cầu mới. Khi gửi lại, hãy:',
          '  - chụp ảnh giấy tờ rõ nét, đủ các góc, không lóa và không bị che;',
          '  - điền đúng các thông tin bạn đã dùng khi đăng ký.',
          '',
        ].join('\n'),
      },
    ]);
  });

  it('is an email only: no user id on its row, nothing on the bell, one mail per event', async () => {
    const { logs, email, push, useCase } = setup();

    await useCase.execute(recoveryResultCommand());
    await useCase.execute(recoveryResultCommand());

    expect(email.sent).toHaveLength(1);
    expect(
      logs.get({
        eventId: recoveryResultCommand().eventId,
        recipientEmail: RECOVERY_RESULT_EMAIL,
        notificationType: 'ACCOUNT_RECOVERY_RESULT',
      }),
    ).toMatchObject({
      recipientUserId: null,
      templateVersion: 'account-recovery-result/v1',
    });
    expect(IN_APP_TYPES.has('ACCOUNT_RECOVERY_RESULT')).toBe(false);
    expect(logs.inApp.rows).toEqual([]);
    expect(push.pushed).toEqual([]);
  });

  it('keeps every line within 76 characters', async () => {
    for (const result of RECOVERY_RESULTS) {
      const { email, useCase } = setup();
      await useCase.execute({ ...recoveryResultCommand(), result });
      for (const line of email.sent[0].body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
