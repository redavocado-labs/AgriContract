import type { EscrowRemedyRejectedRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.escrow_remedy_rejected_requested` -> the Operator (design §4,
 * D93; milestone-escrow design §6.8). escrow-service refused a whole finalized
 * remedy decision because its legs add up to more than the money still
 * locked: no bank command was sent, and resending cannot help.
 *
 * The command names no recipient: the email goes to `notification.operatorEmail`.
 * There is no platform action for it (Known Limitation, §8c): the email says
 * so, and that it needs a developer.
 */

const SUBJECT = '[AgriContract] Ký quỹ từ chối một quyết định xử lý';

/** Width the reason is wrapped to, within the 76 characters of a line. */
const REASON_WIDTH = 72;

export class NotifyEscrowRemedyRejectedUseCase {
  /**
   * `operatorEmail` is null when OPERATOR_EMAIL is not set: every command
   * then fails with OperatorEmailNotConfiguredError instead of being acked
   * unsent.
   */
  constructor(
    private readonly sender: NotificationSender,
    private readonly operatorEmail: string | null,
  ) {}

  /**
   * One email, claimed and recorded as every other; a failure rethrows and
   * the redelivery sends it unless it is already SENT. There is no platform
   * user behind the address, so no recipient id.
   */
  async execute(command: EscrowRemedyRejectedRequestedCommand): Promise<void> {
    if (this.operatorEmail === null) {
      throw new OperatorEmailNotConfiguredError(command.eventId);
    }
    await this.sender.send(
      command.eventId,
      COMMAND_KINDS.escrowRemedyRejected,
      this.operatorEmail,
      SUBJECT,
      escrowRemedyRejectedBody(command),
    );
  }
}

/**
 * The email text of `escrow-remedy-rejected/v2`. Changing it is a new version
 * of the template: rows already written name the text they sent. The fixed
 * lines stay within 76 characters and the reason is wrapped to 72.
 */
export function escrowRemedyRejectedBody(
  command: EscrowRemedyRejectedRequestedCommand,
): string {
  const rejectedAt = new Date(command.rejectedAt);
  return [
    'escrow-service đã từ chối toàn bộ một quyết định xử lý: tổng các khoản',
    'chuyển lớn hơn số tiền hợp đồng còn đang phong tỏa, nên không lệnh ngân hàng',
    'nào được gửi. Vận hành bình thường không bao giờ tới đây: đây là dấu',
    'hiệu lỗi tính toán hoặc lỗi dữ liệu.',
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Quyết định:   ${command.remedyDecisionId}`,
    'Thời điểm từ chối:',
    `${vietnamInstant(rejectedAt)}`,
    'Lý do escrow-service đưa ra:',
    ...wrap(command.reason, REASON_WIDTH),
    '',
    'Nền tảng không có thao tác nào cho việc này: gửi lại không giúp được,',
    'và hợp đồng vẫn ở trạng thái ACTIVE. Cần lập trình viên tìm lỗi.',
    '',
  ].join('\n');
}
