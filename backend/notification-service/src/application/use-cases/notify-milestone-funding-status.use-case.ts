import type {
  MilestoneFundingStatusRequestedCommand,
  MilestoneFundingStatusType,
  NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.milestone_funding_status_requested` -> the recipients the
 * command names (design §4; milestone-escrow design §6b). The buyer's money
 * for a milestone is locked in escrow before the seller has to prepare it:
 * - FUNDING_REMINDER: have the money ready for the lock;
 * - FUNDING_FAILED: escrow ran out of lock retries. Nothing is taken and
 *   nobody is in breach yet; the buyer has a cure window, an operator can
 *   retry the lock, and the seller's delivery clock is paused;
 * - FUNDING_CURE_DEADLINE: the end of that window, after which the platform
 *   records a funding breach by the buyer (unless the failure was the bank's
 *   or the platform's).
 *
 * The text depends on the recipient's role: the buyer is told what to do,
 * the seller what it means for delivery, anyone else (an operator) the facts
 * and the retry.
 */

type Kind = (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS];

const KINDS: Record<MilestoneFundingStatusType, Kind> = {
  FUNDING_REMINDER: COMMAND_KINDS.milestoneFundingReminder,
  FUNDING_FAILED: COMMAND_KINDS.milestoneFundingFailed,
  FUNDING_CURE_DEADLINE: COMMAND_KINDS.milestoneFundingCureDeadline,
};

const SUBJECTS: Record<MilestoneFundingStatusType, string> = {
  FUNDING_REMINDER: 'Nhắc phong tỏa tiền cho một đợt của hợp đồng',
  FUNDING_FAILED: 'Phong tỏa tiền đợt không thành, hợp đồng',
  FUNDING_CURE_DEADLINE: 'Hạn khắc phục phong tỏa tiền đợt, hợp đồng',
};

/** Width free text is wrapped to, within the 76 characters of a line. */
const REASON_WIDTH = 72;

export class NotifyMilestoneFundingStatusUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(
    command: MilestoneFundingStatusRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] ${SUBJECTS[command.statusType]} ${command.contractId}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KINDS[command.statusType],
        recipient.email,
        subject,
        milestoneFundingBody(command, recipient),
        recipient.userId,
      );
    }
  }
}

type Audience = 'BUYER' | 'SELLER' | 'OTHER';

const audienceOf = (recipient: NotificationRecipient): Audience =>
  recipient.role === 'BUYER' || recipient.role === 'SELLER'
    ? recipient.role
    : 'OTHER';

const NOT_THE_BUYERS_FAULT = ['trừ khi lỗi thuộc về ngân hàng hoặc nền tảng.'];

const TEXT: Record<
  MilestoneFundingStatusType,
  { intro: string[]; deadline: string; by: Record<Audience, string[]> }
> = {
  FUNDING_REMINDER: {
    intro: [
      'Đây là lời nhắc phong tỏa tiền cho một đợt của hợp đồng trên AgriContract.',
    ],
    deadline: 'Phong tỏa tiền trước:',
    by: {
      BUYER: [
        'Tiền của đợt sẽ được chuyển từ tài khoản của bạn sang tài khoản ký',
        'quỹ và phong tỏa lại. Hãy bảo đảm đủ tiền để phong tỏa thành công:',
        'chưa phong tỏa được thì bên bán chưa phải chuẩn bị đợt này.',
      ],
      SELLER: [
        'Bên mua đã được nhắc phong tỏa tiền cho đợt này. Khi tiền của đợt chưa',
        'được phong tỏa, bạn chưa phải chuẩn bị đợt, và hạn giao của đợt lùi theo',
        'số ngày làm việc phải chờ phong tỏa tiền.',
      ],
      OTHER: [
        'Bên mua đã được nhắc phong tỏa tiền cho đợt này. Bên bán chưa phải chuẩn',
        'bị đợt cho đến khi tiền của đợt được phong tỏa.',
      ],
    },
  },
  FUNDING_FAILED: {
    intro: [
      'Phong tỏa tiền của bên mua cho một đợt không thành sau mọi lần thử lại.',
      'Đợt chưa được phong tỏa tiền. Chưa ai bị trừ tiền, và chưa bên nào vi phạm.',
    ],
    deadline: 'Hết hạn khắc phục:',
    by: {
      BUYER: [
        'Bạn vẫn có thể khắc phục: chuẩn bị đủ tiền và báo nhân viên vận hành',
        'AgriContract để phong tỏa lại. Nếu hết hạn khắc phục mà đợt vẫn chưa được',
        'phong tỏa tiền, nền tảng ghi nhận bạn vi phạm nghĩa vụ phong tỏa tiền,',
        ...NOT_THE_BUYERS_FAULT,
      ],
      SELLER: [
        'Thời hạn giao của đợt này tạm dừng: bạn chưa phải chuẩn bị hay giao',
        'đợt cho đến khi tiền được phong tỏa, và hạn giao lùi theo số ngày làm việc',
        'phải chờ. Nếu hết hạn khắc phục mà bên mua vẫn chưa phong tỏa tiền, bạn có',
        'thể chấm dứt phần còn lại của hợp đồng do bên mua vi phạm, hoặc tiếp',
        'tục chờ.',
      ],
      OTHER: [
        'Nhân viên vận hành có thể phong tỏa lại khi bên mua xác nhận đã đủ tiền,',
        'hoặc khi sự cố ngân hàng hay nền tảng đã được khắc phục. Lỗi thuộc về',
        'ngân hàng hoặc nền tảng không tính là lỗi của bên mua.',
      ],
    },
  },
  FUNDING_CURE_DEADLINE: {
    intro: [
      'Một đợt của hợp đồng trên AgriContract vẫn chưa được phong tỏa tiền, và',
      'thời gian khắc phục có hạn.',
    ],
    deadline: 'Hạn:',
    by: {
      BUYER: [
        'Hãy phong tỏa tiền trước hạn. Sau hạn, nền tảng ghi nhận bạn vi phạm',
        'nghĩa vụ phong tỏa tiền,',
        ...NOT_THE_BUYERS_FAULT,
      ],
      SELLER: [
        'Nếu đến hạn bên mua vẫn chưa phong tỏa tiền, bạn có thể chấm dứt phần còn',
        'lại của hợp đồng do bên mua vi phạm, hoặc tiếp tục chờ. Khi chưa phong tỏa',
        'tiền, bạn chưa phải chuẩn bị đợt này.',
      ],
      OTHER: [
        'Nếu đến hạn đợt vẫn chưa được phong tỏa tiền, nền tảng ghi nhận bên mua vi',
        'phạm nghĩa vụ phong tỏa tiền,',
        ...NOT_THE_BUYERS_FAULT,
      ],
    },
  },
};

/**
 * The email text of the three templates: `milestone-funding-reminder/v2`,
 * `milestone-funding-failed/v2` and `milestone-funding-cure-deadline/v2`.
 * Changing one is a new version of that template: rows already written name
 * the text they sent. The fixed lines stay within 76 characters and the
 * reason is wrapped to 72.
 */
export function milestoneFundingBody(
  command: MilestoneFundingStatusRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const text = TEXT[command.statusType];
  const lines = [
    ...text.intro,
    '',
    `Hợp đồng:  ${command.contractId}`,
    `Đợt:       ${command.milestoneId}`,
  ];

  if (command.deadline !== null) {
    const deadline = new Date(command.deadline);
    lines.push(text.deadline, `${vietnamInstant(deadline)}`);
  } else if (command.statusType === 'FUNDING_CURE_DEADLINE') {
    lines.push(`${text.deadline} không kèm trong thông báo này`);
  }
  // A blank reason says nothing: no "Lý do:" heading over an empty line.
  if (command.reason !== null && command.reason.trim() !== '') {
    lines.push('Lý do:', ...wrap(command.reason, REASON_WIDTH));
  }

  lines.push('', ...text.by[audienceOf(recipient)], '');
  return lines.join('\n');
}
