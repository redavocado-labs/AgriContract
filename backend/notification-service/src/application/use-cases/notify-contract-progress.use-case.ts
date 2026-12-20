import type {
  ContractActivatedRequestedCommand,
  ContractOfferReceivedRequestedCommand,
  ContractParty,
  ContractSignatureRecordedRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamTime } from '../vietnam-time';

/*
 * The D147 commands of contract-service (design §4, §11): an offer or new
 * terms for the other party, the first signature for the party that has not
 * signed, and the activation for both. Vietnamese texts (D146). Each email
 * also lands on the recipient's in-app bell (NotificationSender, §11.1).
 *
 * One email per recipient, each claimed and recorded on its own, in the
 * command's order; a failure rethrows and the redelivery skips whoever is
 * already SENT.
 */

const PARTY = { BUYER: 'Bên mua', SELLER: 'Bên bán' } as const;

const at = (iso: string): string =>
  `${vietnamTime(new Date(iso))} (giờ Việt Nam)`;

/** contract-offer-received/v1 and contract-terms-revised/v1. */
export class NotifyContractOfferReceivedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(command: ContractOfferReceivedRequestedCommand): Promise<void> {
    const revised = command.reason === 'TERMS_REVISED';
    const kind = revised
      ? COMMAND_KINDS.contractTermsRevised
      : COMMAND_KINDS.contractOfferReceived;
    const subject = revised
      ? `[AgriContract] Điều khoản hợp đồng ${command.contractId} đã thay đổi`
      : `[AgriContract] Đề nghị hợp đồng mới ${command.contractId}`;
    const body = offerReceivedBody(command);
    for (const recipient of command.recipients) {
      await this.sender.send(
        command,
        kind,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

export function offerReceivedBody(
  command: ContractOfferReceivedRequestedCommand,
): string {
  const party = PARTY[command.changedBy];
  const lines =
    command.reason === 'TERMS_REVISED'
      ? [
          `${party} đã lưu điều khoản mới cho hợp đồng ${command.contractId}`,
          `lúc ${at(command.changedAt)}.`,
          '',
          'Chữ ký hoặc mã OTP đang chờ trên bản điều khoản cũ không còn dùng',
          'được nữa. Hãy xem lại điều khoản mới trước khi ký.',
        ]
      : [
          `${party} đã gửi cho bạn đề nghị hợp đồng ${command.contractId}`,
          `lúc ${at(command.changedAt)}.`,
          '',
          'Hãy mở hợp đồng trên AgriContract để xem điều khoản.',
        ];
  return [
    ...lines,
    '',
    'Mã vân tay của bản điều khoản này (SHA-256):',
    command.signedContentHash,
    'Hợp đồng chỉ ràng buộc khi cả hai bên ký đúng bản có mã vân tay này.',
    '',
  ].join('\n');
}

/** contract-signature-recorded/v1. */
export class NotifyContractSignatureRecordedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(
    command: ContractSignatureRecordedRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] Đối tác đã ký hợp đồng ${command.contractId}`;
    const body = signatureRecordedBody(command);
    for (const recipient of command.recipients) {
      await this.sender.send(
        command,
        COMMAND_KINDS.contractSignatureRecorded,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

export function signatureRecordedBody(
  command: ContractSignatureRecordedRequestedCommand,
): string {
  return [
    `${PARTY[command.signedBy satisfies ContractParty]} đã ký hợp đồng ${command.contractId}`,
    `lúc ${at(command.signedAt)}.`,
    '',
    'Hợp đồng đang chờ bạn ký đúng bản điều khoản có mã vân tay (SHA-256):',
    command.signedContentHash,
    '',
  ].join('\n');
}

/** contract-activated/v1. */
export class NotifyContractActivatedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(command: ContractActivatedRequestedCommand): Promise<void> {
    const subject = `[AgriContract] Hợp đồng ${command.contractId} đã có hiệu lực`;
    const body = contractActivatedBody(command);
    for (const recipient of command.recipients) {
      await this.sender.send(
        {
          eventId: command.eventId,
          contractId: command.contractId,
          milestoneId: command.firstMilestoneId,
          occurredAt: command.occurredAt,
        },
        COMMAND_KINDS.contractActivated,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

export function contractActivatedBody(
  command: ContractActivatedRequestedCommand,
): string {
  const lines = [
    `Hợp đồng ${command.contractId} đã có hiệu lực`,
    `từ ${at(command.activatedAt)}: tiền cọc của hai bên đã được khoá.`,
  ];
  if (command.firstMilestoneId !== null) {
    lines.push(
      '',
      `Đợt giao hàng đầu tiên: ${command.firstMilestoneId}.`,
      'Xem hạn giao của đợt này trên AgriContract.',
    );
  }
  lines.push('');
  return lines.join('\n');
}
