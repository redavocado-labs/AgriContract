import type { AuditDigestRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.audit_digest_requested` -> the weekly digest (design §4;
 * hash-chain design §5.1). audit-service publishes it only after
 * VerifyChainJob set WEEKLY_VERIFY_OK, so the email can say the check
 * passed. Its value is the head hash kept outside the platform, with a
 * timestamp the platform does not control (hash-chain design §6): each
 * record's hash covers the one before it, so if this hash ever disappears
 * from the chain, records written before the email were changed.
 *
 * Software Buyer contacts only: any other role refuses the command before
 * anyone is mailed.
 */

const KIND = COMMAND_KINDS.auditDigest;

const ROLES = ['SOFTWARE_BUYER'] as const;

const SUBJECT =
  '[AgriContract] Tóm tắt chuỗi kiểm toán hằng tuần: kiểm tra đạt';

export class NotifyAuditDigestUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own. Every
   * recipient is tried even if the email to one fails (sendToEach); the
   * redelivery skips whoever is already SENT. Throws
   * RecipientRoleRefusedError, mailing nobody, if a recipient is not a
   * Software Buyer contact.
   */
  async execute(command: AuditDigestRequestedCommand): Promise<void> {
    requireRecipientRoles(
      command.eventId,
      KIND.eventType,
      command.recipients,
      ROLES,
    );
    const body = auditDigestBody(command);

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        SUBJECT,
        body,
        recipient.userId,
      ),
    );
  }
}

/**
 * The email text of `audit-digest/v2`. Changing it is a new template
 * version: rows already written name the text they sent.
 */
export function auditDigestBody(command: AuditDigestRequestedCommand): string {
  return [
    'Kiểm tra hằng tuần chuỗi kiểm toán của AgriContract đã đạt: mọi bản',
    'ghi kiểm toán vẫn cho đúng mã băm đã lưu, và mã băm neo OpenTimestamps',
    'gần nhất vẫn nằm trong chuỗi.',
    '',
    'Mã băm của bản ghi mới nhất trong chuỗi (SHA-256):',
    command.recordHash,
    '',
    'Hãy giữ email này. Mỗi bản ghi kiểm toán được băm cùng bản ghi trước',
    'nó, nên mã băm này bao gồm mọi bản ghi đến nay. Nếu một ngày mã băm này',
    'không còn trong chuỗi kiểm toán của nền tảng, các bản ghi viết trước',
    'khi gửi email này đã bị thay đổi.',
    '',
  ].join('\n');
}
