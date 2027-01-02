import type {
  AccountRecoveryResultRequestedCommand,
  RecoveryResult,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';

/*
 * `notification.account_recovery_result_requested` (D184, user-service
 * design §14) -> the person who asked for an account back with identity
 * papers. They cannot sign in, so this mail is the only way they learn the
 * result. REJECTED gives no reason and does not say whether an account
 * exists: an impostor must not learn what to fix.
 *
 * The texts are those of `account-recovery-result/v1`; changing one is a new
 * template version. Every line stays within 76 characters.
 */

const KIND = COMMAND_KINDS.accountRecoveryResult;

const TEXT: Record<RecoveryResult, { subject: string; body: string }> = {
  COMPLETED: {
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
  REJECTED: {
    subject: '[AgriContract] Yêu cầu khôi phục tài khoản không được chấp nhận',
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
};

export class NotifyAccountRecoveryResultUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /** Email only: with no userId, nothing lands on the in-app bell. */
  async execute(command: AccountRecoveryResultRequestedCommand): Promise<void> {
    const { subject, body } = TEXT[command.result];
    await this.sender.send(
      command,
      KIND,
      command.recipientEmail,
      subject,
      body,
    );
  }
}
