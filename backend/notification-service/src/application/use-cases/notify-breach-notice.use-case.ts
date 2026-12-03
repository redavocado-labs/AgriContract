import type { BreachNoticeRequestedCommand, BreachSeverity } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { reasonLines } from './breach-reasons';

/*
 * `notification.breach_notice_requested` -> both parties (design §4;
 * milestone-escrow design §6.4; D96). The formal notice that a BreachCase is
 * open, with the time it was reported: the start of the evidence chain. It
 * is an allegation, not a decision, and the email says so. The command does
 * not say which party is alleged to have breached, so neither does the email.
 */

const KIND = COMMAND_KINDS.breachNotice;

const SEVERITIES: Record<BreachSeverity, string> = {
  MINOR: 'nhẹ (MINOR)',
  MATERIAL: 'nghiêm trọng (MATERIAL)',
};

/** A file id or a plain reference: anything else is counted, not shown. */
const SHOWN_REFERENCE = /^[A-Za-z0-9._:/-]{1,64}$/;

export class NotifyBreachNoticeUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(command: BreachNoticeRequestedCommand): Promise<void> {
    const subject = `[AgriContract] Mở vụ việc vi phạm hợp đồng ${command.contractId}`;
    const body = breachNoticeText(command);

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

/**
 * The email text of `breach-notice/v2`. Changing it is a new version of the
 * template: rows already written name the text they sent. Every line stays
 * within 76 characters.
 */
export function breachNoticeText(
  command: BreachNoticeRequestedCommand,
): string {
  const reported = new Date(command.reportedAt);
  const shown = command.evidenceRefs.filter((ref) => SHOWN_REFERENCE.test(ref));
  const hidden = command.evidenceRefs.length - shown.length;

  const evidence =
    command.evidenceRefs.length === 0
      ? ['Bằng chứng: chưa có tệp nào gắn vào vụ việc.']
      : [
          `Bằng chứng: ${command.evidenceRefs.length} tệp`,
          ...shown.map((ref) => `- ${ref}`),
          ...(hidden > 0 ? [`- ${hidden} tệp khác không hiển thị ở đây`] : []),
        ];

  return [
    'Đây là thông báo chính thức: một vụ việc vi phạm đã được mở đối với',
    'hợp đồng của bạn trên AgriContract.',
    '',
    `Hợp đồng:    ${command.contractId}`,
    `Vụ việc:     ${command.breachCaseId}`,
    ...reasonLines('Lý do:       ', command.breachReasonCode),
    `Mức độ:      ${SEVERITIES[command.severity]}`,
    'Thời điểm báo:',
    `${vietnamInstant(reported)}`,
    '',
    ...evidence,
    '',
    'Đây là cáo buộc, chưa phải quyết định: chưa ai bị phạt và không có',
    'khoản tiền nào bị chuyển vì cáo buộc này cho đến khi có quyết định.',
    'Bạn sẽ nhận email khi có quyết định.',
    '',
  ].join('\n');
}
