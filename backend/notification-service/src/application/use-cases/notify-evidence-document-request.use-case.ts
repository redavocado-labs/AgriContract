import type { NotificationKind } from '../../domain/notification-log';
import type {
  EvidenceDocumentRequestRequestedCommand,
  EvidenceDocumentRequestStage,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { sendToEach } from './staff-recipients';

/*
 * `notification.evidence_document_request_requested` (D135, hash-chain design
 * §8): the buyer asks for the original plot documents of a contract's EUDR
 * evidence package, and the seller organisation decides each request. The
 * command carries neither the buyer's reason nor the seller's note, so the
 * mails send the reader to the request on AgriContract for them.
 *
 * The contract's dedup key is requestId + stage + recipient, not the event:
 * the log's event_id is the requestId, and each stage has its own type.
 */

const TEXT: Record<
  EvidenceDocumentRequestStage,
  { kind: NotificationKind; subject: string; intro: string; lines: string[] }
> = {
  REQUESTED: {
    kind: COMMAND_KINDS.evidenceDocumentsRequested,
    subject: 'Bên mua yêu cầu giấy tờ gốc của lô đất',
    intro: 'Bên mua yêu cầu bổ sung giấy tờ gốc của lô đất vào gói bằng chứng',
    lines: [
      'Tổ chức của bạn quyết định từng yêu cầu. Chỉ chấp thuận khi người đứng',
      'tên trên giấy tờ đã đồng ý chia sẻ: khi đó AgriContract tạo một bản bổ',
      'sung có kèm giấy tờ gốc cho bên mua. Nếu từ chối, gói bằng chứng hiện có',
      'không thay đổi.',
      '',
      'Xem lý do của bên mua và trả lời yêu cầu trên AgriContract:',
    ],
  },
  APPROVED: {
    kind: COMMAND_KINDS.evidenceDocumentsApproved,
    subject: 'Bên bán đã chấp thuận yêu cầu giấy tờ gốc',
    intro: 'Bên bán đã chấp thuận bổ sung giấy tờ gốc vào gói bằng chứng',
    lines: [
      'AgriContract tạo một bản bổ sung có kèm giấy tờ gốc, với mã vân tay',
      'riêng. Gói bằng chứng hiện có không thay đổi.',
      '',
      'Xem và tải bản bổ sung trên AgriContract khi bản này đã sẵn sàng:',
    ],
  },
  DECLINED: {
    kind: COMMAND_KINDS.evidenceDocumentsDeclined,
    subject: 'Bên bán đã từ chối yêu cầu giấy tờ gốc',
    intro: 'Bên bán đã từ chối bổ sung giấy tờ gốc vào gói bằng chứng',
    lines: [
      'Gói bằng chứng hiện có không thay đổi: kết quả đối chiếu và mã vân tay',
      'của giấy tờ vẫn nằm trong gói.',
      '',
      'Xem yêu cầu và phản hồi của bên bán trên AgriContract:',
    ],
  },
};

export class NotifyEvidenceDocumentRequestUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly webAppUrl: string,
  ) {}

  async execute(
    command: EvidenceDocumentRequestRequestedCommand,
  ): Promise<void> {
    const { kind, subject } = TEXT[command.stage];
    const body = evidenceDocumentRequestBody(command, this.webAppUrl);
    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.requestId,
        kind,
        recipient.email,
        `[AgriContract] ${subject}`,
        body,
        recipient.userId,
      ),
    );
  }
}

/**
 * The email text of each stage's `/v1`. Changing one is a new template
 * version. Lines stay within 76 characters, except the link.
 */
export function evidenceDocumentRequestBody(
  command: EvidenceDocumentRequestRequestedCommand,
  webAppUrl: string,
): string {
  const { intro, lines } = TEXT[command.stage];
  return [
    intro,
    'EUDR của hợp đồng:',
    command.contractId,
    '',
    `Gói bằng chứng:  ${command.packageId}`,
    `Mã yêu cầu:      ${command.requestId}`,
    '',
    ...lines,
    `${webAppUrl}/contracts/${command.contractId}`,
    '',
  ].join('\n');
}
