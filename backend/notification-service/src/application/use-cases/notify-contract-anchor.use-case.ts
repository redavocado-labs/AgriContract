import { canonicalJson } from '../canonical-json';
import { vietnamInstant } from '../vietnam-time';
import type { ContractAnchorRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';

/*
 * `notification.contract_anchor_requested` -> the signed-contract email
 * (design §4). This is the structured-snapshot mail, not the final document:
 * the PDF is `notification.contract_document_ready_requested` (§3.3). So the
 * body carries the terms as the canonical JSON the signature covers, which the
 * parties keep as their own copy of what they signed.
 *
 * The snapshot is rendered whole and never field by field: the command
 * declares it as a plain object with no required property, so a summary line
 * would read a field the contract does not promise, and the hash below is only
 * evidence if the reader can see every byte it covers. Those bytes are the
 * RFC 8785 line, printed on its own; the pretty-printed copy is for reading
 * and would not hash to `signedContentHash`.
 */

const KIND = COMMAND_KINDS.contractAnchor;

export class NotifyContractAnchorUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own
   * (`recipient_user_id` included, so the row names the account as well as the
   * address). Sent in the command's recipient order, awaited one at a time: a
   * failure on the first recipient leaves the rest unsent and rethrows, and
   * the redelivery skips whoever is already SENT.
   */
  async execute(command: ContractAnchorRequestedCommand): Promise<void> {
    const subject = `[AgriContract] Hợp đồng đã ký ${command.contractId}`;
    const body = anchorBody(command);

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
 * The email text of `contract-anchor/v2`. Changing it is a new template
 * version: rows already written name the text they sent.
 */
export function anchorBody(command: ContractAnchorRequestedCommand): string {
  return [
    `Hợp đồng ${command.contractId} đã được ký lúc`,
    `${vietnamInstant(new Date(command.signedAt))}.`,
    '',
    `Mã vân tay của nội dung đã ký (SHA-256): ${command.signedContentHash}`,
    '',
    'Mã vân tay đó là SHA-256 của dòng chuẩn hoá bên dưới (RFC 8785 JSON',
    'Canonicalization Scheme, UTF-8), đúng như được in: một dòng, không thêm',
    'khoảng trắng. Phần trình bày dễ đọc phía sau là cùng điều khoản đó,',
    'nhưng mã vân tay không bao gồm phần trình bày này.',
    'Hãy giữ email này: nó giúp bạn chứng minh sau này rằng điều khoản không',
    'bị thay đổi.',
    '',
    'Dạng chuẩn hoá (phần mã vân tay bao gồm):',
    canonicalJson(command.contractTermsSnapshot),
    '',
    'Điều khoản đã ký, trình bày để đọc:',
    JSON.stringify(command.contractTermsSnapshot, null, 2),
    '',
  ].join('\n');
}
