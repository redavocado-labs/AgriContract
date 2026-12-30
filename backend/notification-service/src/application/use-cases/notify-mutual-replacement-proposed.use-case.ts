import type { MutualReplacementProposedRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.mutual_replacement_proposed_requested` -> "the other party
 * proposes to replace the contract by a new one" (D128, milestone-escrow
 * design §6.6). The contract stays in force until the proposal is confirmed
 * and both parties have signed the new one; it is then closed with nobody at
 * fault, its money returned as in a mutual termination. Not confirming by
 * `expiresAt` is the refusal.
 */

const PROPOSER = { BUYER: 'Bên mua', SELLER: 'Bên bán' } as const;

export class NotifyMutualReplacementProposedUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly webAppUrl: string,
  ) {}

  /** A failure rethrows and the redelivery skips whoever is already SENT. */
  async execute(
    command: MutualReplacementProposedRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] Đề nghị thay thế hợp đồng ${command.contractId}`;
    const body = mutualReplacementProposedBody(command, this.webAppUrl);
    for (const recipient of command.recipients) {
      await this.sender.send(
        command,
        COMMAND_KINDS.mutualReplacementProposed,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

/**
 * The email text of `mutual-replacement-proposed/v1`. Changing it is a new
 * template version. Lines stay within 76 characters, except the link.
 */
export function mutualReplacementProposedBody(
  command: MutualReplacementProposedRequestedCommand,
  webAppUrl: string,
): string {
  return [
    `${PROPOSER[command.proposedBy]} đề nghị thay thế hợp đồng trên AgriContract`,
    `${command.contractId} bằng một hợp đồng mới.`,
    '',
    'Thời điểm đề nghị:',
    vietnamInstant(new Date(command.proposedAt)),
    '',
    'Hợp đồng hiện tại vẫn có hiệu lực cho đến khi đề nghị được xác nhận và',
    'cả hai bên đã ký hợp đồng mới. Khi đó hợp đồng hiện tại đóng lại và',
    'không bên nào có lỗi:',
    '- tiền cọc còn lại của mỗi bên được trả lại cho bên đã nộp;',
    '- tiền đang phong tỏa của đợt chưa giao được hoàn lại cho bên mua;',
    '- các đợt đã tất toán giữ nguyên;',
    '- không áp dụng phạt và uy tín của hai bên không bị ảnh hưởng.',
    '',
    'Để đồng ý, hãy xem điều khoản mới và xác nhận trên trang hợp đồng:',
    `${webAppUrl}/contracts/${command.contractId}`,
    'trước:',
    vietnamInstant(new Date(command.expiresAt)),
    'Nếu bạn không xác nhận trước thời điểm đó, đề nghị hết hiệu lực và hợp',
    'đồng hiện tại tiếp tục như đã ký. Bạn không cần làm gì để từ chối.',
    '',
  ].join('\n');
}
