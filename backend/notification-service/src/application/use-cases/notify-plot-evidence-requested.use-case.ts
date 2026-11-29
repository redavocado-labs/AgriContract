import type {
  PlotEvidenceReason,
  PlotEvidenceRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamTime } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.plot_evidence_requested` -> the seller (D104, UC12 MSG26;
 * product design §2.3c). The Operator reviewed one of the seller's plots and
 * chose REQUEST_EVIDENCE: the seller is told which plot, why it is under
 * review, the Operator's note, and what to upload on "Lô đất của tôi" (a
 * cadastral extract, UC10, or a field photo, UC11). The text is Vietnamese,
 * as the seller reads it (#727).
 *
 * A province mismatch (D107, #758: the plot's coordinates touch no part of
 * the declared province) asks for the cadastral extract only, as it states
 * the parcel's province; the field photo is for forest-risk plots (§2.3c).
 */

const KIND = COMMAND_KINDS.plotEvidenceRequested;

const SUBJECT = '[AgriContract] Cần bổ sung bằng chứng cho lô đất của bạn';

/** Width the Operator's note is wrapped to; indented by 2, within 76. */
const NOTE_WIDTH = 72;

/** One line per reason; the wording of #727, with what it means. */
const REASON_LINES: Record<PlotEvidenceReason, string> = {
  OVERLAP: 'Trùng lô với người bán khác (lô chồng lên lô của người khác)',
  DUPLICATE: 'Khai trùng (ranh giới giống hệt một lô đã được khai)',
  FOREST_RISK: 'Rủi ro rừng (lô có thể nằm trong vùng rừng)',
  PROVINCE_MISMATCH: 'Lệch tỉnh (toạ độ lô không nằm trong tỉnh bạn đã khai)',
};

/** What to upload when no reason is a province mismatch: either evidence. */
const EITHER_EVIDENCE = [
  'Vào trang "Lô đất của tôi" trên AgriContract và tải lên cho lô này một',
  'trong hai loại bằng chứng:',
  '  - trích lục địa chính (JPG, PNG hoặc PDF), hoặc',
  '  - ảnh thực địa: ảnh JPG chụp tại lô bằng điện thoại, có vị trí GPS,',
  '    chụp trong vòng 7 ngày (chỉ dùng được khi lô có nhãn rủi ro rừng).',
];

/**
 * What to upload when a reason is a province mismatch, alone or with others:
 * the cadastral extract, which also answers the other reasons.
 */
const CADASTRAL_EXTRACT_ONLY = [
  'Vào trang "Lô đất của tôi" trên AgriContract và tải lên cho lô này trích',
  'lục địa chính (JPG, PNG hoặc PDF) ghi rõ tỉnh của thửa đất. Ảnh thực địa',
  'không thay được trích lục khi lô lệch tỉnh.',
];

export class NotifyPlotEvidenceRequestedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email, claimed and recorded as every other; a failure rethrows and
   * the redelivery sends it unless it is already SENT.
   */
  async execute(command: PlotEvidenceRequestedCommand): Promise<void> {
    await this.sender.send(
      command.eventId,
      KIND,
      command.recipientEmail,
      SUBJECT,
      plotEvidenceRequestedBody(command),
      command.userId,
    );
  }
}

/**
 * The email text of `plot-evidence-requested/v1`. Changing it is a new
 * template version: rows already written name the text they sent. The fixed
 * lines stay within 76 characters; the plot label is the seller's own text,
 * quoted on a line of its own as sent, and the note is wrapped to 72.
 */
export function plotEvidenceRequestedBody(
  command: PlotEvidenceRequestedCommand,
): string {
  const requestedAt = new Date(command.requestedAt);
  const label =
    command.householdLabel.trim() === ''
      ? '(lô chưa có tên)'
      : command.householdLabel;
  // The contract allows a reason twice; the seller reads it once.
  const reasons = [...new Set(command.reasons)];

  return [
    'Operator của AgriContract đã xem xét một lô đất bạn đã khai và cần bạn',
    'bổ sung bằng chứng cho lô này.',
    '',
    'Lô đất:',
    `  ${label}`,
    '',
    'Lý do xem xét:',
    ...reasons.map((reason) => `  - ${REASON_LINES[reason]}`),
    '',
    'Ghi chú của Operator:',
    ...wrap(command.operatorNote.trim(), NOTE_WIDTH).map((line) =>
      `  ${line}`.trimEnd(),
    ),
    '',
    'Việc cần làm:',
    ...(reasons.includes('PROVINCE_MISMATCH')
      ? CADASTRAL_EXTRACT_ONLY
      : EITHER_EVIDENCE),
    'Sau khi bạn nộp, Operator sẽ xem xét lại lô.',
    '',
    'Yêu cầu lúc:',
    `${vietnamTime(requestedAt)} giờ Việt Nam (${requestedAt.toISOString()} UTC)`,
    '',
  ].join('\n');
}
