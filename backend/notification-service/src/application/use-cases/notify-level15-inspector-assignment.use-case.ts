import type {
  Level15InspectorAssignmentRequestedCommand,
  Level15InspectorStage,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';

/*
 * `notification.level1_5_inspector_assignment_requested` -> the assigned
 * inspector (design §4, D57; inspection design §2.5). inspection-service
 * picked this inspector at random for a Level 1.5 inspection of a disputed
 * milestone.
 *
 * ASSIGNED gives the case, the report due date and the free cancellation
 * deadline: until then the parties may still end the dispute (concession or
 * agreed settlement) and the case is cancelled, so the inspector should not
 * start before it. CANCELLED says the case is closed: no visit, no report.
 */

type Kind = (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS];

const KINDS: Record<Level15InspectorStage, Kind> = {
  ASSIGNED: COMMAND_KINDS.level15InspectorAssigned,
  CANCELLED: COMMAND_KINDS.level15InspectorCancelled,
};

const SUBJECTS: Record<Level15InspectorStage, string> = {
  ASSIGNED: '[AgriContract] Bạn được giao một vụ giám định Level 1.5',
  CANCELLED: '[AgriContract] Vụ giám định Level 1.5 của bạn đã bị huỷ',
};

export class NotifyLevel15InspectorAssignmentUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email of the stage's kind to the one inspector, claimed and recorded
   * as every other; a failure rethrows and the redelivery sends it unless it
   * is already SENT.
   */
  async execute(
    command: Level15InspectorAssignmentRequestedCommand,
  ): Promise<void> {
    await this.sender.send(
      command.eventId,
      KINDS[command.stage],
      command.recipient.email,
      SUBJECTS[command.stage],
      level15InspectorAssignmentBody(command),
      command.recipient.userId,
    );
  }
}

/**
 * The email text of `level1-5-inspector-assigned/v2` and
 * `level1-5-inspector-cancelled/v2`. Changing one is a new version of that
 * template: rows already written name the text they sent. Every line stays
 * within 76 characters, and the instants read unbroken.
 */
export function level15InspectorAssignmentBody(
  command: Level15InspectorAssignmentRequestedCommand,
): string {
  const details = [
    `Hợp đồng:   ${command.contractId}`,
    `Đợt:        ${command.milestoneId}`,
    `Vụ giám định: ${command.commissionId}`,
  ];
  let lines: string[];

  switch (command.stage) {
    case 'ASSIGNED':
      lines = [
        'Bạn được giao giám định Level 1.5 cho một đợt giao đang tranh chấp.',
        '',
        ...details,
        '',
        'Hạn nộp báo cáo:',
        instant(command.reportDueAt),
        '',
        'Vụ việc vẫn có thể bị huỷ cho đến:',
        instant(command.freeCancelUntil),
        'Đừng bắt đầu giám định trước thời điểm đó. Nếu hai bên kết thúc tranh',
        'chấp trước, vụ việc bị huỷ và bạn sẽ được báo qua email.',
      ];
      break;
    case 'CANCELLED':
      lines = [
        'Vụ giám định Level 1.5 bạn được giao đã bị huỷ: hai bên đã kết thúc',
        'tranh chấp của đợt giao.',
        '',
        'Vụ việc đã đóng. Không cần đến hiện trường và không cần báo cáo.',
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
