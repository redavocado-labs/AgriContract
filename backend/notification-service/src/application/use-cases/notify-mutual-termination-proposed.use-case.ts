import { capitalize } from '../vietnamese';
import {
  MUTUAL_TERMINATION_MAX_PROPOSALS,
  type MutualTerminationProposedRequestedCommand,
  type NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.mutual_termination_proposed_requested` -> "the other party
 * proposes to end the contract by mutual agreement" (D105; milestone-escrow
 * design §6.5). The email says who proposed, until when the recipient can
 * confirm, and what confirming means: the contract ends with nobody at
 * fault, what is left of each deposit goes back to whoever paid it, a
 * milestone payment locked for a milestone not yet delivered goes back to the
 * buyer, and no penalty or reputation effect. Not confirming by `expiresAt` is the refusal:
 * there is nothing to click, and the contract goes on as signed.
 *
 * A recipient who is not the other party (an OPERATOR, should the publisher
 * add one) gets the same facts without the "you can" lines.
 */

const KIND = COMMAND_KINDS.mutualTerminationProposed;

const PARTY_NAME = { BUYER: 'bên mua', SELLER: 'bên bán' } as const;

export class NotifyMutualTerminationProposedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT.
   */
  async execute(
    command: MutualTerminationProposedRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] Đề nghị chấm dứt hợp đồng ${command.contractId}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command,
        KIND,
        recipient.email,
        subject,
        mutualTerminationProposedBody(command, recipient),
        recipient.userId,
      );
    }
  }
}

const instantLine = (iso: string): string => {
  const instant = new Date(iso);
  return `${vietnamInstant(instant)}`;
};

/**
 * The email text of `mutual-termination-proposed/v3`. Changing it is a new
 * template version: rows already written name the text they sent. Lines stay
 * within 76 characters.
 */
export function mutualTerminationProposedBody(
  command: MutualTerminationProposedRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const proposer = PARTY_NAME[command.proposedBy];
  const isOtherParty =
    recipient.role !== command.proposedBy &&
    (recipient.role === 'BUYER' || recipient.role === 'SELLER');

  const lines = [
    `${capitalize(proposer)} đề nghị chấm dứt hợp đồng trên AgriContract`,
    `${command.contractId} theo thoả thuận.`,
    '',
    'Thời điểm đề nghị:',
    instantLine(command.proposedAt),
    `Đây là lần đề nghị thứ ${command.proposalNumber} trong ${MUTUAL_TERMINATION_MAX_PROPOSALS} lần ${proposer} được đề nghị với hợp đồng này.`,
    '',
    'Nếu đề nghị được xác nhận, hợp đồng chấm dứt và không bên nào có lỗi:',
    '- tiền cọc còn lại của mỗi bên được trả lại cho bên đã nộp;',
    '- tiền đang phong tỏa của đợt chưa giao được hoàn lại cho bên mua;',
    '- các đợt đã tất toán giữ nguyên;',
    '- không áp dụng phạt và uy tín của hai bên không bị ảnh hưởng.',
    '',
  ];
  if (isOtherParty) {
    lines.push(
      'Để đồng ý, hãy xác nhận đề nghị trên trang hợp đồng ở AgriContract',
      'trước:',
      instantLine(command.expiresAt),
      'Nếu bạn không xác nhận trước thời điểm đó, đề nghị hết hiệu lực và hợp',
      'đồng tiếp tục như đã ký. Bạn không cần làm gì để từ chối.',
    );
  } else {
    lines.push(
      'Bên kia có thể xác nhận đến:',
      instantLine(command.expiresAt),
      'Nếu không được xác nhận trước thời điểm đó, đề nghị hết hiệu lực và',
      'hợp đồng tiếp tục như đã ký.',
    );
  }
  lines.push('');
  return lines.join('\n');
}
