import type {
  Level2CommissionRequestedCommand,
  Level2Commodity,
  Level2ContestingRole,
  Level2IssueType,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.level2_commission_requested` -> the Level 2 organisation, the
 * buyer and the seller (D114/D115; inspection design §3). The party found at
 * fault contested a decision based on a Level 1.5 report and chose the
 * Level 2 inspection the signed contract provides for, by the organisation
 * it names.
 *
 * The organisation (the INSPECTOR recipient, no account) gets the request:
 * the case, where to acknowledge, who receives the final report at the same
 * time (the platform intake mailbox and both parties), the requested date,
 * and who bears the fee. No link into the platform: it cannot log in.
 *
 * The buyer and the seller get the same neutral notice: who contested, by
 * whom and by when the report comes, that the result is final, and that they
 * can still end the dispute until it is confirmed. Nobody is called at fault.
 */

const REQUEST = COMMAND_KINDS.level2CommissionRequest;
const NOTICE = COMMAND_KINDS.level2CommissionNotice;

/** Every line of these texts stays within 76 characters. */
const WIDTH = 76;

const COMMODITY_NAME: Record<Level2Commodity, string> = { COFFEE: 'cà phê' };

const ISSUE_NAME: Record<Level2IssueType, string> = {
  QUANTITY: 'khối lượng',
  QUALITY: 'chất lượng',
};

const PARTY_NAME: Record<Level2ContestingRole, string> = {
  BUYER: 'Bên mua',
  SELLER: 'Bên bán',
};

export class NotifyLevel2CommissionRequestedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, in the command's order: the request to the
   * organisation, the notice to each party. Each is claimed and recorded on
   * its own; a failure rethrows and the redelivery skips whoever is already
   * SENT.
   */
  async execute(command: Level2CommissionRequestedCommand): Promise<void> {
    for (const recipient of command.recipients) {
      const isOrganisation = recipient.role === 'INSPECTOR';
      await this.sender.send(
        command.eventId,
        isOrganisation ? REQUEST : NOTICE,
        recipient.email,
        isOrganisation
          ? `[AgriContract] Đề nghị giám định Level 2 – hợp đồng ${command.contractId}`
          : `[AgriContract] Đã yêu cầu giám định Level 2 – hợp đồng ${command.contractId}`,
        isOrganisation
          ? level2CommissionRequestBody(command)
          : level2CommissionNoticeBody(command),
        recipient.userId,
      );
    }
  }
}

const instantLine = (iso: string): string => {
  const instant = new Date(iso);
  return `${vietnamInstant(instant)}`;
};

/** The organisation's name as signed, on lines of its own, indented by 2. */
const orgLines = (org: string): string[] =>
  wrap(org.trim(), WIDTH - 2).map((line) => `  ${line}`);

/**
 * The email text of `level2-commission-request/v2`, to the organisation.
 * Changing it is a new template version: rows already written name the text
 * they sent. The organisation's name is wrapped to 76 characters, never cut.
 * Each address stands alone on its line, with no punctuation around it, so
 * that it can be copied as it is: only an address longer than 76 characters
 * itself makes a longer line, and it is never cut either.
 */
export function level2CommissionRequestBody(
  command: Level2CommissionRequestedCommand,
): string {
  const { contractContext: context } = command;
  return [
    'AgriContract đề nghị giám định Level 2 theo một hợp đồng đã ký có ghi',
    'tên tổ chức của quý vị:',
    ...orgLines(command.org),
    '',
    'Thông tin tham chiếu:',
    `Vụ giám định: ${command.commissionId}`,
    `Hợp đồng:   ${command.contractId}`,
    `Đợt:        ${command.milestoneId}`,
    `Hàng hoá:   ${COMMODITY_NAME[context.commodity]}`,
    `Nội dung:   ${ISSUE_NAME[context.issueType]}`,
    '',
    'Vui lòng xác nhận bằng cách trả lời tới địa chỉ dưới đây, ghi số hồ sơ',
    'hoặc số việc của quý vị trong tiêu đề:',
    command.intakeAddress,
    '',
    'Gửi báo cáo cuối cùng đồng thời tới cả ba địa chỉ dưới đây:',
    'AgriContract:',
    command.intakeAddress,
    'Bên mua:',
    command.buyer.email,
    'Bên bán:',
    command.seller.email,
    '',
    'Ngày đề nghị nộp báo cáo:',
    instantLine(command.reportDueAt),
    '',
    'Phí giám định do quý vị thoả thuận trực tiếp; theo hợp đồng, bên thua',
    'tranh chấp chịu phí này.',
    '',
  ].join('\n');
}

/**
 * The email text of `level2-commission-notice/v2`, the same for the buyer
 * and the seller. Neutral: it says who contested, never who is at fault.
 */
export function level2CommissionNoticeBody(
  command: Level2CommissionRequestedCommand,
): string {
  const { contractContext: context } = command;
  return [
    `${PARTY_NAME[context.contestedByRole]} phản đối quyết định Level 1.5 và chọn giám định Level 2`,
    'bởi:',
    ...orgLines(command.org),
    '',
    `Hợp đồng:   ${command.contractId}`,
    `Đợt:        ${command.milestoneId}`,
    `Nội dung:   ${ISSUE_NAME[context.issueType]}`,
    '',
    ...wrap(
      `${command.org.trim()} gửi báo cáo trực tiếp cho bạn, bên kia ` +
        'và AgriContract.',
      WIDTH,
    ),
    '',
    'Hạn dự kiến nhận báo cáo:',
    instantLine(command.reportDueAt),
    '',
    'Kết quả giám định này là cuối cùng. Bên thua tranh chấp chịu phí giám',
    'định.',
    '',
    'Cho đến khi báo cáo được xác nhận, bạn vẫn có thể kết thúc tranh chấp',
    'bằng cách chấp nhận hoặc thoả thuận, trên trang của đợt giao.',
    '',
  ].join('\n');
}
