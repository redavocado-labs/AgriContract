import type {
  ActivationCancelRequestedCommand,
  NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.activation_cancel_requested` -> "the other party asked to
 * cancel" (design §4, D42). The contract was signed but never became ACTIVE
 * because a deposit lock failed. One party has now recorded a cancel request;
 * this tells the other party what that means so that silence is a choice:
 * - if they request the cancel too, the refund of the deposits starts at once;
 * - if they do nothing, the single request is enough from
 *   `oneSidedCancelAllowedFrom`, and contract-service then cancels on its own
 *   unless the requester withdraws first (DELETE .../activation/cancel).
 * Nobody breached, so nobody is penalised (D42: no deposit is forfeited).
 * If the deposits get locked first (an Operator retry), the contract becomes
 * ACTIVE and every cancel request lapses: the email says so, not promising
 * the cancel.
 *
 * A recipient who is not the other party (an OPERATOR, should the publisher
 * add one) gets the same facts without the "you can" lines.
 */

const KIND = COMMAND_KINDS.activationCancelRequested;

export class NotifyActivationCancelRequestedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(command: ActivationCancelRequestedCommand): Promise<void> {
    const subject = `[AgriContract] Yêu cầu huỷ hợp đồng ${command.contractId}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        activationCancelBody(command, recipient),
        recipient.userId,
      );
    }
  }
}

const PARTY_NAME = { BUYER: 'Bên mua', SELLER: 'Bên bán' } as const;

/**
 * The email text of `activation-cancel-requested/v2`. Changing it is a new
 * template version: rows already written name the text they sent. Lines stay
 * within 76 characters.
 */
export function activationCancelBody(
  command: ActivationCancelRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const requester = PARTY_NAME[command.requestedByRole];
  const isOtherParty =
    recipient.role !== command.requestedByRole &&
    (recipient.role === 'BUYER' || recipient.role === 'SELLER');
  const from = new Date(command.oneSidedCancelAllowedFrom);
  const fromLine = `${vietnamInstant(from)}`;

  const lines = [
    `${requester} đã yêu cầu huỷ hợp đồng`,
    `${command.contractId}.`,
    '',
    'Hợp đồng đã ký nhưng chưa bắt đầu thực hiện, vì tiền cọc chưa phong tỏa',
    'được. Không bên nào vi phạm, nên không bên nào bị phạt.',
    '',
  ];
  if (isOtherParty) {
    lines.push(
      'Nếu bạn cũng muốn huỷ, hãy gửi yêu cầu huỷ trên AgriContract: khi cả',
      'hai bên đã yêu cầu, tiền cọc được hoàn lại ngay.',
      '',
      `Nếu bạn không làm gì, chỉ riêng yêu cầu của ${requester.toLowerCase()} là đủ kể từ:`,
      fromLine,
      `Nếu đến lúc đó ${requester.toLowerCase()} không rút yêu cầu, hợp đồng bị huỷ`,
      'và tiền cọc được hoàn lại mà bạn không cần làm gì thêm.',
    );
  } else {
    lines.push(
      `Nếu bên kia không cùng yêu cầu, chỉ riêng yêu cầu của ${requester.toLowerCase()}`,
      'là đủ kể từ:',
      fromLine,
    );
  }
  // D42: an Operator retry that locks the deposits first makes the contract
  // ACTIVE and every cancel request lapses, so the cancel is not promised.
  lines.push(
    '',
    'Nếu tiền cọc được phong tỏa trước thời điểm đó, hợp đồng bắt đầu thực hiện',
    'như đã ký và mọi yêu cầu huỷ hết hiệu lực.',
    '',
  );
  return lines.join('\n');
}
