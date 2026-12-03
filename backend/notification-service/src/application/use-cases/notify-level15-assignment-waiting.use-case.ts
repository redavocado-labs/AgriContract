import type {
  Level15AssignmentWaitingRequestedCommand,
  Level15WaitingReason,
  Level15WaitingStage,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.level1_5_assignment_waiting_requested` -> the Operator (design
 * §4, D49; inspection design §2.5). A Level 1.5 inspection request found no
 * inspector to assign: inspection-service keeps it waiting and retries on its
 * own, and tells the Operator when the wait starts, at most once per business
 * day while it lasts, and when it ends: an inspector was finally assigned, or
 * the request was cancelled because the dispute ended first (D57).
 *
 * The command names no recipient: the email goes to `notification.operatorEmail`.
 * It names no inspector either, and neither does the email. What the Operator
 * can do is ask an Admin for more INSPECTOR accounts; picking an inspector by
 * hand is not a way out (assignment stays random, inspection design §2.5).
 */

type Kind = (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS];

const KINDS: Record<Level15WaitingStage, Kind> = {
  WAITING_STARTED: COMMAND_KINDS.level15WaitingStarted,
  STILL_WAITING: COMMAND_KINDS.level15StillWaiting,
  ASSIGNED: COMMAND_KINDS.level15AssignedAfterWait,
  CANCELLED: COMMAND_KINDS.level15WaitingCancelled,
};

const SUBJECTS: Record<Level15WaitingStage, string> = {
  WAITING_STARTED:
    '[AgriContract] Yêu cầu giám định Level 1.5 đang chờ giám định viên',
  STILL_WAITING:
    '[AgriContract] Yêu cầu giám định Level 1.5 vẫn đang chờ giám định viên',
  ASSIGNED:
    '[AgriContract] Yêu cầu giám định Level 1.5 đang chờ đã có giám định viên',
  CANCELLED: '[AgriContract] Yêu cầu giám định Level 1.5 đang chờ đã bị huỷ',
};

const REASONS: Record<Level15WaitingReason, string[]> = {
  NO_ELIGIBLE: ['Không có giám định viên nào đủ điều kiện nhận yêu cầu.'],
  ALL_EXCLUDED: [
    'Mọi giám định viên đủ điều kiện đều đã được giao đợt này một lần, nên',
    'không ai nhận lại được.',
  ],
};

export class NotifyLevel15AssignmentWaitingUseCase {
  /**
   * `operatorEmail` is null when OPERATOR_EMAIL is not set: every command
   * then fails with OperatorEmailNotConfiguredError instead of being acked
   * unsent.
   */
  constructor(
    private readonly sender: NotificationSender,
    private readonly operatorEmail: string | null,
  ) {}

  /**
   * One email of the stage's kind, claimed and recorded as every other; a
   * failure rethrows and the redelivery sends it unless it is already SENT.
   * There is no platform user behind the address, so no recipient id.
   */
  async execute(
    command: Level15AssignmentWaitingRequestedCommand,
  ): Promise<void> {
    if (this.operatorEmail === null) {
      throw new OperatorEmailNotConfiguredError(command.eventId);
    }
    await this.sender.send(
      command.eventId,
      KINDS[command.stage],
      this.operatorEmail,
      SUBJECTS[command.stage],
      level15AssignmentWaitingBody(command),
    );
  }
}

const WHAT_TO_DO = [
  'Bạn có thể:',
  '- Đề nghị quản trị viên tạo thêm tài khoản INSPECTOR. Yêu cầu được giao',
  '  tự động, ngẫu nhiên, ngay khi có giám định viên đủ điều kiện.',
  '- Không tự chọn giám định viên: không có cách giao thủ công.',
];

/**
 * The email text of the four templates: `level1-5-waiting-started/v2`,
 * `level1-5-still-waiting/v2`, `level1-5-assigned-after-wait/v2` and
 * `level1-5-waiting-cancelled/v2`. Changing
 * one is a new version of that template: rows already written name the text
 * they sent. Every line stays within 76 characters.
 */
export function level15AssignmentWaitingBody(
  command: Level15AssignmentWaitingRequestedCommand,
): string {
  const details = [
    `Hợp đồng:  ${command.contractId}`,
    `Đợt:       ${command.milestoneId}`,
    'Chờ từ:',
    instant(command.waitingSince),
  ];
  let lines: string[];

  switch (command.stage) {
    case 'WAITING_STARTED':
      lines = [
        'Chưa giao được yêu cầu giám định Level 1.5 cho giám định viên nào.',
        ...REASONS[command.reason],
        '',
        'Yêu cầu đang chờ, và inspection-service tiếp tục thử giao. Trong lúc',
        'chờ, bạn được nhắc tối đa một lần mỗi ngày làm việc, và được báo khi',
        'yêu cầu đã được giao.',
        '',
        ...details,
        '',
        ...WHAT_TO_DO,
      ];
      break;
    case 'STILL_WAITING':
      lines = [
        'Yêu cầu giám định Level 1.5 vẫn đang chờ giám định viên.',
        ...REASONS[command.reason],
        '',
        ...details,
        '',
        ...WHAT_TO_DO,
      ];
      break;
    case 'ASSIGNED':
      lines = [
        'Yêu cầu giám định Level 1.5 đang chờ nay đã được giao cho một giám',
        'định viên. Bạn không cần làm gì thêm.',
        '',
        'Hạn nộp báo cáo tính từ lúc giao, không tính từ lúc bắt đầu chờ.',
        '',
        ...details,
      ];
      break;
    case 'CANCELLED':
      lines = [
        'Yêu cầu giám định Level 1.5 đang chờ đã bị huỷ: tranh chấp của đợt',
        'đã kết thúc, do một bên chấp nhận hoặc hai bên thoả thuận, trước khi',
        'giao được cho giám định viên.',
        '',
        'Sẽ không giao cho giám định viên nào. Bạn không cần làm gì thêm.',
        '',
        ...details,
      ];
      break;
  }

  lines.push('');
  return lines.join('\n');
}

function instant(value: string): string {
  const date = new Date(value);
  return `${vietnamInstant(date)}`;
}
