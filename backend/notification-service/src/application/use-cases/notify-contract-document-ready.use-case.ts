import { createHash } from 'node:crypto';
import type { ContractDocumentReadyRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { DocumentFileMismatchError } from '../notification-errors';
import type { NotificationSender } from '../notification-sender';
import type { DocumentFiles, StoredFile } from '../ports/document-files.port';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.contract_document_ready_requested` -> buyer and seller: the
 * final signed contract PDF (design §3.3, §4). The canonical Phase 2
 * final-contract email.
 *
 * The PDF is not in the command. It is read from file-service by the trusted
 * `fileId` once per delivery, before anyone is mailed, and must hash to the
 * command's `documentFileHash`: file-service already refuses to hand over
 * bytes that differ from what it stored, and this check ties those bytes to
 * the hash the body prints, so no recipient gets a PDF the email contradicts.
 * - not READY (404) or file-service unavailable: retried, nobody mailed yet
 *   on this delivery;
 * - a different hash, or a read no retry can change (401, size cap):
 *   dead-lettered at once by the route, unsent.
 *
 * Dedup is by `documentId` (design §5, the contract's x-deduplication-key):
 * it is the row's event key, so another command for the same document never
 * sends the final PDF twice to the same address.
 */

const KIND = COMMAND_KINDS.contractFinalPdf;

export class NotifyContractDocumentReadyUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly files: DocumentFiles,
  ) {}

  /**
   * A redelivery after every recipient is SENT (the ack was lost) returns
   * before reading the PDF: file-service being down or the file gone by then
   * must not retry and dead-letter a command nobody is missing a mail of.
   * Otherwise the PDF is read once and mailed to whoever is not SENT yet;
   * send() claims each, so a concurrent delivery still sends nothing twice.
   */
  async execute(command: ContractDocumentReadyRequestedCommand): Promise<void> {
    const pending: typeof command.recipients = [];
    for (const recipient of command.recipients) {
      if (
        !(await this.sender.alreadySent(
          command.documentId,
          KIND,
          recipient.email,
        ))
      ) {
        pending.push(recipient);
      }
    }
    if (pending.length === 0) return;

    const file = await this.files.readReady(command.fileId);
    const sha256 = createHash('sha256').update(file.content).digest('hex');
    if (sha256 !== command.documentFileHash) {
      throw new DocumentFileMismatchError(command.eventId, command.fileId);
    }

    const subject = `[AgriContract] Bản hợp đồng đã ký hoàn chỉnh ${command.contractId}`;
    const body = contractDocumentReadyBody(command, file);
    const attachment = {
      filename: attachmentName(command.contractId),
      contentType: file.contentType,
      content: file.content,
    };

    for (const recipient of pending) {
      await this.sender.send(
        // The semantic key (design §5): one final PDF per document and recipient.
        {
          eventId: command.documentId,
          contractId: command.contractId,
          occurredAt: command.occurredAt,
        },
        KIND,
        recipient.email,
        subject,
        body,
        recipient.userId,
        [attachment],
      );
    }
  }
}

/** The name the PDF is attached under. */
export const attachmentName = (contractId: string): string =>
  `contract-${contractId}.pdf`;

/**
 * The email text of `contract-final-pdf/v3`. Changing it is a new version of
 * the template: rows already written name the text they sent. The row keeps
 * this text, not the PDF (design §3.3), so the text names everything that
 * identifies the attachment: file id, name, size and SHA-256. Every fixed
 * line stays within 76 characters; a long templateVersion may make its own
 * line longer.
 */
export function contractDocumentReadyBody(
  command: ContractDocumentReadyRequestedCommand,
  file: StoredFile,
): string {
  const generated = new Date(command.generatedAt);
  return [
    'Bản hợp đồng đã ký hoàn chỉnh đã sẵn sàng. Tệp PDF được đính kèm email',
    'này.',
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Văn bản:      ${command.documentId}`,
    `Mẫu:          ${command.templateCode}`,
    `Phiên bản:    ${command.templateVersion}`,
    'Thời điểm tạo:',
    `${vietnamInstant(generated)}`,
    '',
    'Tệp PDF đính kèm:',
    `Mã tệp:       ${command.fileId}`,
    `Tên tệp:      ${attachmentName(command.contractId)}`,
    `Dung lượng:   ${file.content.length} byte`,
    'SHA-256 của tệp PDF (documentFileHash):',
    command.documentFileHash,
    '',
    'SHA-256 của điều khoản hợp đồng đã ký dùng để tạo tệp',
    '(sourceContentHash):',
    command.sourceContentHash,
    '',
    'SHA-256 của tệp đính kèm đã được đối chiếu với documentFileHash trước',
    'khi gửi email này. Để tự kiểm tra, hãy tính SHA-256 của tệp đính kèm:',
    'kết quả phải bằng giá trị trên. Hai mã này trả lời hai câu hỏi khác',
    'nhau: documentFileHash xác định tệp PDF này, sourceContentHash xác định',
    'nội dung hợp đồng đã ký mà tệp trình bày.',
    '',
    ...signatureLines(command.signingCertificateFingerprint),
  ].join('\n');
}

/** The footer of D141, once the command names the certificate that signed the PDF. */
function signatureLines(fingerprint: string | null): string[] {
  if (fingerprint === null) return [];
  return [
    'Tệp PDF có chữ ký số của sàn. Dấu vân tay SHA-256 của chứng thư ký',
    '(signingCertificateFingerprint, in thành hai dòng):',
    // 32 pairs do not fit in 76 characters: 16 on each line.
    fingerprint.slice(0, 48),
    fingerprint.slice(48),
    'Hãy so với chứng thư của chữ ký khi mở tệp bằng trình đọc PDF. Nếu hai',
    'dấu vân tay khác nhau, tệp đó không phải do sàn ký.',
    '',
  ];
}
