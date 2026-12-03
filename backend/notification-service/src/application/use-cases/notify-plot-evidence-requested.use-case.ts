import type {
  PlotEvidenceReason,
  PlotEvidenceRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.plot_evidence_requested` -> the seller (D104, UC12 MSG26;
 * product design §2.3c). The Operator reviewed one of the seller's plots and
 * chose REQUEST_EVIDENCE: the seller is told which plot, why it is under
 * review, the Operator's note, and what to upload on "My plots" (a cadastral
 * extract, UC10, or a field photo, UC11). The text is English, like every
 * other notification mail (#727); the Operator's note is quoted as written.
 *
 * A province mismatch (D107, #758: the plot's coordinates touch no part of
 * the declared province) asks for the cadastral extract only, as it states
 * the parcel's province; the field photo is for forest-risk plots (§2.3c).
 */

const KIND = COMMAND_KINDS.plotEvidenceRequested;

const SUBJECT =
  '[AgriContract] Cần bổ sung bằng chứng cho một vùng trồng của bạn';

/** Width the Operator's note is wrapped to; indented by 2, within 76. */
const NOTE_WIDTH = 72;

/** One line per reason; the wording of #727, with what it means. */
const REASON_LINES: Record<PlotEvidenceReason, string> = {
  OVERLAP: 'Chồng lấn với vùng trồng của bên bán khác (ranh giới cắt nhau)',
  DUPLICATE: 'Trùng vùng trồng (cùng ranh giới với một vùng đã khai)',
  FOREST_RISK: 'Rủi ro rừng (vùng trồng có thể nằm trong khu vực rừng)',
  PROVINCE_MISMATCH: 'Sai tỉnh (vùng trồng không nằm trong tỉnh bạn đã khai)',
};

/** What to upload when no reason is a province mismatch: either evidence. */
const EITHER_EVIDENCE = [
  'Tại trang "Vùng trồng của tôi" trên AgriContract, tải lên một trong các',
  'tài liệu sau cho vùng trồng:',
  '  - trích lục địa chính (JPG, PNG hoặc PDF), hoặc',
  '  - ảnh hiện trường: ảnh JPG chụp tại vùng trồng bằng điện thoại, có vị',
  '    trí GPS, trong vòng 7 ngày gần nhất (chỉ cho vùng trồng có nhãn rủi',
  '    ro rừng).',
];

/**
 * What to upload when a reason is a province mismatch, alone or with others:
 * the cadastral extract, which also answers the other reasons.
 */
const CADASTRAL_EXTRACT_ONLY = [
  'Tại trang "Vùng trồng của tôi" trên AgriContract, tải lên trích lục địa',
  'chính (JPG, PNG hoặc PDF) của vùng trồng có ghi tỉnh của thửa đất. Ảnh',
  'hiện trường không thay được trích lục khi sai tỉnh.',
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
 * The email text of `plot-evidence-requested/v2`. Changing it is a new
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
      ? '(vùng trồng chưa đặt tên)'
      : command.householdLabel;
  // The contract allows a reason twice; the seller reads it once.
  const reasons = [...new Set(command.reasons)];

  return [
    'Nhân viên vận hành AgriContract đã xem xét một vùng trồng bạn khai và',
    'cần thêm bằng chứng.',
    '',
    'Vùng trồng:',
    `  ${label}`,
    '',
    'Lý do xem xét:',
    ...reasons.map((reason) => `  - ${REASON_LINES[reason]}`),
    '',
    'Ghi chú của nhân viên vận hành:',
    ...wrap(command.operatorNote.trim(), NOTE_WIDTH).map((line) =>
      `  ${line}`.trimEnd(),
    ),
    '',
    'Việc cần làm:',
    ...(reasons.includes('PROVINCE_MISMATCH')
      ? CADASTRAL_EXTRACT_ONLY
      : EITHER_EVIDENCE),
    'Khi bạn đã tải lên, nhân viên vận hành sẽ xem xét lại vùng trồng.',
    '',
    'Thời điểm yêu cầu:',
    `${vietnamInstant(requestedAt)}`,
    '',
  ].join('\n');
}
