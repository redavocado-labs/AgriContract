import type { EscrowRemedyLegAlertRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { vnd } from '../vnd';

/*
 * `notification.escrow_remedy_leg_alert_requested` -> the Operator (design §4,
 * D93; milestone-escrow design §6.8). A money leg of a finalized remedy
 * decision was refused by the bank and escrow-service has no resend left, so
 * the contract cannot reach SETTLED or TERMINATED until someone acts.
 *
 * The command names no recipient: the email goes to `notification.operatorEmail`.
 * It gives the bank command id to grep the bank log for, and the one action
 * there is: fix the cause, then resend the contract's failed legs.
 */

const SUBJECT =
  '[AgriContract] Ngân hàng từ chối một khoản chuyển theo quyết định, hết lượt gửi lại';

export class NotifyEscrowRemedyLegAlertUseCase {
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
  async execute(command: EscrowRemedyLegAlertRequestedCommand): Promise<void> {
    if (this.operatorEmail === null) {
      throw new OperatorEmailNotConfiguredError(command.eventId);
    }
    await this.sender.send(
      command.eventId,
      COMMAND_KINDS.escrowRemedyLegFailed,
      this.operatorEmail,
      SUBJECT,
      escrowRemedyLegAlertBody(command),
    );
  }
}

/**
 * The email text of `escrow-remedy-leg-failed/v2`. Changing it is a new
 * version of the template: rows already written name the text they sent.
 * Every line stays within 76 characters, and the ids read unbroken.
 */
export function escrowRemedyLegAlertBody(
  command: EscrowRemedyLegAlertRequestedCommand,
): string {
  const since = new Date(command.since);
  return [
    'Ngân hàng đã từ chối một khoản chuyển tiền của quyết định đã chốt, và',
    'escrow-service đã hết lượt gửi lại. Hợp đồng vẫn ở trạng thái ACTIVE:',
    'hợp đồng không thể tất toán hay chấm dứt cho đến khi khoản này xong.',
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Quyết định:   ${command.remedyDecisionId}`,
    `Khoản chuyển: ${command.remedyLegId}`,
    `Bên nhận:     ${command.party}`,
    `Số tiền:      ${vnd(command.amount)}`,
    `Lệnh ngân hàng: ${command.bankCommandEventId}`,
    'Thất bại từ:',
    `${vietnamInstant(since)}`,
    '',
    'Tìm mã lệnh ngân hàng trong log của bank-service để biết vì sao ngân',
    'hàng từ chối (bật kill switch, lỗi ngân hàng).',
    '',
    'Khi đã khắc phục nguyên nhân, bấm gửi lại cho hợp đồng này:',
    'POST /api/v1/contracts/{contractId}/remedy/retry-legs',
    'escrow-service sẽ gửi lại mọi khoản chuyển thất bại của hợp đồng với mã',
    'lệnh ngân hàng ban đầu, nên ngân hàng không bao giờ ghi một khoản hai',
    'lần. Các khoản đã xong không bị gửi lại. Không thể đổi số tiền hay bên',
    'nhận ở đây: một khoản thanh toán khác cần một quyết định mới.',
    '',
  ].join('\n');
}
