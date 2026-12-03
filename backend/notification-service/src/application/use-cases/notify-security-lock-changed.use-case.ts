import type { SecurityLockChangedRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.security_lock_changed_requested` -> "the system lock is on /
 * off" (design §4; bank design §3.5.3-§3.5.5). The External Verifier signs an
 * emergency lock or unlock; once bank-service commits it, this email goes to
 * the Admin (to investigate) and the External Verifier (to confirm the
 * command was applied). Buyers and sellers are never mailed: they are told
 * only once the affected contracts are known (bank design §3.5.4).
 *
 * The External Verifier is the Software Buyer organisation that holds the
 * signing key (hash-chain design §4.4); the contract has no role of its own
 * for it, so ADMIN and SOFTWARE_BUYER are the roles this command may reach.
 * Any other refuses it before anyone is mailed.
 *
 * `reason` is the verifier's own text, shown as sent.
 */

const KIND = COMMAND_KINDS.securityLockChanged;

const ROLES = ['ADMIN', 'SOFTWARE_BUYER'] as const;

const SUBJECTS = {
  LOCKED: '[AgriContract] Đã bật khoá an ninh: dừng mọi giao dịch tiền',
  UNLOCKED: '[AgriContract] Đã gỡ khoá an ninh: giao dịch tiền hoạt động lại',
} as const;

export class NotifySecurityLockChangedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own; every
   * recipient is tried even if the email to one fails, and the first
   * failure is rethrown so the redelivery retries only the unsent ones.
   */
  async execute(command: SecurityLockChangedRequestedCommand): Promise<void> {
    requireRecipientRoles(
      command.eventId,
      KIND.eventType,
      command.recipients,
      ROLES,
    );
    const subject = SUBJECTS[command.action];
    const body = securityLockChangedBody(command);

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        body,
        recipient.userId,
      ),
    );
  }
}

/**
 * The email text of `security-lock-changed/v2`. Changing it is a new
 * template version: rows already written name the text they sent.
 */
export function securityLockChangedBody(
  command: SecurityLockChangedRequestedCommand,
): string {
  const at = new Date(command.timestamp);
  const when = `${vietnamInstant(at)}`;
  const reason = command.reason.trim() === '' ? '(không nêu)' : command.reason;

  const lines =
    command.action === 'LOCKED'
      ? [
          'Lệnh khoá khẩn cấp có chữ ký của External Verifier đã được áp dụng',
          'lúc:',
          when,
          '',
          'Trong thời gian khoá, ngân hàng từ chối mọi lệnh khoá cọc, giải ngân,',
          'tịch thu và hoàn tiền trên mọi hợp đồng: không có tiền nào chuyển',
          'trên nền tảng. Chỉ lệnh mở khoá có chữ ký của External Verifier mới',
          'gỡ được; quản trị viên nền tảng không gỡ được.',
          '',
          `Lý do kèm lệnh khoá: ${reason}`,
        ]
      : [
          'Lệnh mở khoá có chữ ký của External Verifier đã được áp dụng lúc:',
          when,
          '',
          'Ngân hàng xử lý lại các lệnh khoá cọc, giải ngân, tịch thu và hoàn',
          'tiền. Các lệnh đã bị từ chối trong thời gian khoá vẫn bị từ chối: gỡ',
          'khoá không chạy lại các lệnh đó.',
          '',
          `Lý do kèm lệnh mở khoá: ${reason}`,
        ];

  lines.push(
    '',
    'Email này chỉ gửi tới quản trị viên nền tảng và External Verifier.',
    'Bên mua và bên bán không được báo qua email này.',
    '',
  );
  return lines.join('\n');
}
