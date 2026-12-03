import type {
  EscrowLegAlertRequestedCommand,
  EscrowLegAlertStage,
  EscrowLegStatus,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { vnd } from '../vnd';

/*
 * `notification.escrow_leg_alert_requested` -> the Operator (design §4, D68;
 * milestone-escrow design §3.1b). escrow-service's leg monitor reports a
 * deposit leg that has waited on the bank too long (STUCK), the same leg
 * getting its bank result after all (RESOLVED), and a return that failed
 * with no resend left (RETURN_EXHAUSTED).
 *
 * The command names no recipient: the email goes to `notification.operatorEmail`.
 * Its point is the bank command id: the Operator greps the bank log for it to
 * tell a replay mismatch, a lost result and a command that never arrived
 * apart (§3.1b "Truy vết").
 */

type Kind = (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS];

const KINDS: Record<EscrowLegAlertStage, Kind> = {
  STUCK: COMMAND_KINDS.escrowLegStuck,
  RESOLVED: COMMAND_KINDS.escrowLegResolved,
  RETURN_EXHAUSTED: COMMAND_KINDS.escrowLegReturnExhausted,
};

const SUBJECTS: Record<EscrowLegAlertStage, string> = {
  STUCK: '[AgriContract] Khoản tiền cọc ký quỹ chờ ngân hàng quá lâu',
  RESOLVED:
    '[AgriContract] Khoản tiền cọc ký quỹ bị treo đã có kết quả ngân hàng',
  RETURN_EXHAUSTED:
    '[AgriContract] Hoàn tiền cọc ký quỹ thất bại, hết lượt gửi lại',
};

const STATUSES: Record<EscrowLegStatus, string> = {
  REQUESTED: 'đã gửi lệnh phong tỏa, chưa có kết quả',
  LOCKED: 'ngân hàng đã phong tỏa',
  FAILED: 'phong tỏa không thành',
  CANCEL_PENDING: 'đã gửi lệnh huỷ, chưa có kết quả',
  CANCELLED: 'đã huỷ',
  RETURN_REQUESTED: 'đã gửi lệnh hoàn, chưa có kết quả',
  RETURN_FAILED: 'hoàn không thành',
  RETURNED: 'đã hoàn cho chủ sở hữu',
};

export class NotifyEscrowLegAlertUseCase {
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
   * One email of the stage's kind, claimed and recorded as every other; a
   * failure rethrows and the redelivery sends it unless it is already SENT.
   * There is no platform user behind the address, so no recipient id.
   */
  async execute(command: EscrowLegAlertRequestedCommand): Promise<void> {
    if (this.operatorEmail === null) {
      throw new OperatorEmailNotConfiguredError(command.eventId);
    }
    await this.sender.send(
      command.eventId,
      KINDS[command.stage],
      this.operatorEmail,
      SUBJECTS[command.stage],
      escrowLegAlertBody(command),
    );
  }
}

const GREP = [
  'Tìm mã lệnh ngân hàng trong log của bank-service:',
  '- có dòng bank_command_replay_mismatch: ngân hàng đã nhận một lệnh khác',
  '  cùng mã nhưng khác nội dung, và sẽ không trả lời lệnh này;',
  '- có dòng sổ cái cho lệnh: ngân hàng đã thực hiện, nhưng kết quả bị mất',
  '  trên đường về escrow-service;',
  '- không có gì: lệnh chưa tới ngân hàng; kiểm tra outbox của',
  '  escrow-service và các hàng đợi dead-letter.',
];

/**
 * The email text of the three templates: `escrow-leg-stuck/v2`,
 * `escrow-leg-resolved/v2` and `escrow-leg-return-exhausted/v2`. Changing one
 * is a new version of that template: rows already written name the text they
 * sent. Every line stays within 76 characters, and the ids read unbroken.
 */
export function escrowLegAlertBody(
  command: EscrowLegAlertRequestedCommand,
): string {
  const details = [
    `Hợp đồng:     ${command.contractId}`,
    `Khoản (leg):  ${command.legId}`,
    `Loại khoản:   ${command.legKind}`,
    `Bên:          ${command.party}`,
    `Trạng thái:   ${command.legStatus} (${STATUSES[command.legStatus]})`,
    `Số tiền:      ${vnd(command.amount)}`,
    `Lệnh ngân hàng: ${command.bankCommandEventId}`,
    command.stage === 'RETURN_EXHAUSTED'
      ? 'Lần hoàn thất bại gần nhất:'
      : 'Chờ từ:',
    instant(command.since),
  ];
  let lines: string[];

  switch (command.stage) {
    case 'STUCK':
      lines = [
        'Một khoản tiền cọc ký quỹ đã chờ ngân hàng lâu hơn dự kiến.',
        'escrow-service đã gửi lệnh tới ngân hàng và chưa có kết quả. Khoản',
        'này giữ nguyên cho đến khi có kết quả; bạn sẽ nhận thêm một email khi',
        'có kết quả.',
        '',
        ...details,
        '',
        ...GREP,
      ];
      break;
    case 'RESOLVED':
      lines = [
        'Khoản tiền cọc ký quỹ đã báo bị treo nay đã có kết quả từ ngân hàng.',
        'Bạn không cần làm gì thêm với khoản này.',
        '',
        ...details,
      ];
      break;
    case 'RETURN_EXHAUSTED':
      lines = [
        'Hoàn tiền cọc ký quỹ cho chủ sở hữu thất bại và đã hết lượt gửi lại:',
        'escrow-service sẽ không tự thử lại lần hoàn này. Tiền cọc chưa được',
        'hoàn.',
        '',
        ...details,
        '',
        'Tìm mã lệnh ngân hàng trong log của bank-service để biết vì sao hoàn',
        'không thành.',
      ];
      break;
  }

  lines.push('');
  return lines.join('\n');
}

function instant(value: string): string {
  const date = new Date(value);
  return `${vietnamInstant(date)}`;
}
