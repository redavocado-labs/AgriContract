import type {
  ContractActivationFailedRequestedCommand,
  FailedLeg,
  NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.contract_activation_failed_requested` -> "the deposits could
 * not be locked" (design §4, milestone-escrow §3.1, D42). Both parties signed,
 * but escrow-service ran out of lock retries for at least one deposit, so the
 * contract stays SIGNED and never became ACTIVE. The email says:
 * - which deposit failed, and the state of each one;
 * - that nobody breached, so nobody is penalised (no deposit forfeited, no
 *   reputation change: the failure is the platform's, D42);
 * - the next steps the command lists: an Operator may retry the lock (if it
 *   succeeds the contract becomes ACTIVE and every cancel request lapses),
 *   and each party may request the cancel; once both asked the refund starts
 *   at once, and from `oneSidedCancelAllowedFrom` one request is enough.
 *
 * A recipient who is not a party (an OPERATOR, should the publisher add one)
 * gets the same facts, with "each party can" instead of "you can".
 */

const KIND = COMMAND_KINDS.contractActivationFailed;

export class NotifyContractActivationFailedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(
    command: ContractActivationFailedRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] Chưa phong tỏa được tiền cọc của hợp đồng ${command.contractId}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        activationFailedBody(command, recipient),
        recipient.userId,
      );
    }
  }
}

const FAILED_DEPOSIT: Record<FailedLeg, string> = {
  BUYER: 'tiền cọc của bên mua',
  SELLER: 'tiền cọc của bên bán',
  BOTH: 'tiền cọc của cả hai bên',
};

/** escrow-service's leg states (OutboxDepositEventPublisher.depositLockFailed). */
const DEPOSIT_STATE = new Map<string, string>([
  ['DEPOSIT_LOCKED', 'đã phong tỏa'],
  ['LOCK_FAILED', 'chưa phong tỏa, phong tỏa không thành'],
  ['NOT_REQUIRED', 'không có, hợp đồng này không yêu cầu'],
]);

/** A state code this template has no words for yet, printed as sent. */
const STATE_CODE = /^[A-Z][A-Z0-9_]{0,39}$/;

/**
 * The contract types the state as a plain string, so a value this template
 * does not know is shown as its code when it looks like one, never as free
 * text: the line must stay short.
 */
function depositState(state: string): string {
  const known = DEPOSIT_STATE.get(state);
  if (known !== undefined) return known;
  return STATE_CODE.test(state) ? `báo là ${state}` : 'không có thông tin';
}

/**
 * The email text of `contract-activation-failed/v2`. Changing it is a new
 * template version: rows already written name the text they sent. Lines stay
 * within 76 characters.
 */
export function activationFailedBody(
  command: ContractActivationFailedRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const isParty = recipient.role === 'BUYER' || recipient.role === 'SELLER';
  const from = new Date(command.oneSidedCancelAllowedFrom);
  const fromLine = `${vietnamInstant(from)}`;

  const lines = [
    'Chưa phong tỏa được tiền cọc của hợp đồng',
    `${command.contractId}`,
    'Hợp đồng đã ký nhưng chưa bắt đầu thực hiện.',
    '',
    `Chưa phong tỏa: ${FAILED_DEPOSIT[command.failedLeg]}.`,
    `Tiền cọc bên mua: ${depositState(command.buyerDepositState)}.`,
    `Tiền cọc bên bán: ${depositState(command.sellerDepositState)}.`,
    '',
    'Không bên nào vi phạm hợp đồng, nên không bên nào bị phạt: không mất',
    'tiền cọc và điểm uy tín không thay đổi.',
    '',
  ];

  const retry = command.nextActions.includes('RETRY_DEPOSIT_LOCK');
  const cancel = command.nextActions.includes('REQUEST_ACTIVATION_CANCEL');
  if (retry || cancel) lines.push('Các bước tiếp theo có thể xảy ra:', '');
  if (retry) {
    lines.push(
      '- Nhân viên vận hành AgriContract có thể phong tỏa lại tiền cọc. Nếu',
      '  phong tỏa được, hợp đồng bắt đầu thực hiện như đã ký và mọi yêu cầu',
      '  huỷ hết hiệu lực.',
      '',
    );
  }
  if (cancel) {
    lines.push(
      isParty
        ? '- Bạn có thể yêu cầu huỷ hợp đồng trên AgriContract. Khi cả hai'
        : '- Mỗi bên có thể yêu cầu huỷ hợp đồng. Khi cả hai',
      '  bên đã yêu cầu, tiền cọc đã phong tỏa (nếu có) được hoàn lại ngay.',
      '  Kể từ thời điểm dưới đây, chỉ cần yêu cầu của một bên:',
      `  ${fromLine}`,
      '',
    );
  }
  return lines.join('\n');
}
