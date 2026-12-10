import type { UserKycResultRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.user_kyc_result_requested` -> "the KYC decision on your
 * organisation" (design §4). An Admin verified or rejected the documents a
 * user submitted for their organisation; the user is told which, and for a
 * rejection the reason the Admin gave, which user-service requires.
 *
 * The email promises no next step: user-service can move a rejected profile
 * back to PENDING (resubmit), but exposes no endpoint for it yet, so telling
 * the user to resubmit would send them to a door that is not there.
 */

const KIND = COMMAND_KINDS.userKycResult;

const SUBJECTS = {
  VERIFIED: '[AgriContract] Tổ chức của bạn đã được xác minh',
  REJECTED: '[AgriContract] Tổ chức của bạn chưa được xác minh',
} as const;

export class NotifyUserKycResultUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email, claimed and recorded as every other; a failure rethrows and
   * the redelivery sends it unless it is already SENT.
   */
  async execute(command: UserKycResultRequestedCommand): Promise<void> {
    await this.sender.send(
      command.eventId,
      KIND,
      command.recipientEmail,
      SUBJECTS[command.result],
      userKycResultBody(command),
      command.userId,
    );
  }
}

/**
 * The email text of `user-kyc-result/v2`. Changing it is a new template
 * version: rows already written name the text they sent. The fixed lines stay
 * within 76 characters; the organisation name and the reason are the user's
 * and the Admin's own text, quoted on lines of their own as sent (a long or
 * non-ASCII one makes nodemailer pick quoted-printable, which is fine).
 */
export function userKycResultBody(
  command: UserKycResultRequestedCommand,
): string {
  const decidedAt = new Date(command.decidedAt);
  const organisation =
    command.organizationName.trim() === ''
      ? '(chưa có tên tổ chức trong hồ sơ)'
      : command.organizationName;

  const lines =
    command.result === 'VERIFIED'
      ? [
          'Việc xác minh hồ sơ (KYC) tổ chức của bạn trên AgriContract đã xong.',
          'Tổ chức sau đã được xác minh:',
          '',
          `  ${organisation}`,
          '',
        ]
      : [
          'Việc xác minh hồ sơ (KYC) tổ chức của bạn trên AgriContract đã xong.',
          'Tổ chức sau chưa được xác minh:',
          '',
          `  ${organisation}`,
          '',
          ...reasonLines(command.reason),
          '',
        ];

  lines.push('Thời điểm quyết định:', `${vietnamInstant(decidedAt)}`, '');
  return lines.join('\n');
}

/** The Admin's reason, each of its lines indented; CRLF read as one break. */
function reasonLines(reason: string | null): string[] {
  if (reason === null || reason.trim() === '') {
    return ['Không nêu lý do.'];
  }
  return [
    'Lý do:',
    ...reason
      .trim()
      .split(/\r\n|\r|\n/)
      .map((line) => `  ${line}`.trimEnd()),
  ];
}
