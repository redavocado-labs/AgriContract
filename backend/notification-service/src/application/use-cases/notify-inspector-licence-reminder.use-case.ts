import { createHash } from 'node:crypto';
import type {
  InspectorLicenceReminderRequestedCommand,
  LicenceReminderStage,
  NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.inspector_licence_reminder_requested` -> "an inspector's
 * licence expires in 7 / 2 days" (D141, user-service design §13), to the
 * INSPECTOR and the OPERATORs, so the inspector pool does not shrink
 * unnoticed. Any other role refuses the command before anyone is mailed.
 *
 * The contract's dedup key is the licence and the stage
 * (inspectorUserId + expiresAt + stage + recipient), not the event: a daily
 * job that publishes the same reminder twice must mail it once. So the log's
 * event_id is a UUID derived from those three, not the eventId. A licence
 * renewed to a new expiry is a new key, reminded again.
 */

const KIND = COMMAND_KINDS.inspectorLicenceReminder;

const DAYS: Record<LicenceReminderStage, number> = { DAYS_7: 7, DAYS_2: 2 };

/**
 * The notification_logs.event_id of a reminder: a UUID-shaped digest of the
 * inspector, the expiry instant (offset-independent) and the stage.
 */
export function licenceReminderKey(
  command: InspectorLicenceReminderRequestedCommand,
): string {
  const expiry = new Date(command.expiresAt).toISOString();
  const hex = createHash('sha256')
    .update(`${command.inspectorUserId}|${expiry}|${command.stage}`)
    .digest('hex');
  return [
    hex.slice(0, 8),
    hex.slice(8, 12),
    `8${hex.slice(13, 16)}`,
    `a${hex.slice(17, 20)}`,
    hex.slice(20, 32),
  ].join('-');
}

export class NotifyInspectorLicenceReminderUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(
    command: InspectorLicenceReminderRequestedCommand,
  ): Promise<void> {
    requireRecipientRoles(
      command.eventId,
      KIND.eventType,
      command.recipients,
      ['INSPECTOR', 'OPERATOR'],
    );
    const key = licenceReminderKey(command);
    const subject = `[AgriContract] Giấy phép giám định sẽ hết hạn sau ${DAYS[command.stage]} ngày`;

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        key,
        KIND,
        recipient.email,
        subject,
        inspectorLicenceReminderBody(command, recipient),
        recipient.userId,
      ),
    );
  }
}

/**
 * The email text of `inspector-licence-reminder/v1`: one text for the
 * INSPECTOR, another for an OPERATOR. Changing it is a new template version.
 */
export function inspectorLicenceReminderBody(
  command: InspectorLicenceReminderRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const days = DAYS[command.stage];
  const last = command.stage === 'DAYS_2' ? ['Đây là lần nhắc cuối.'] : [];
  const expiry = `Hết hạn lúc:     ${vietnamInstant(new Date(command.expiresAt))}`;
  const lines =
    recipient.role === 'INSPECTOR'
      ? [
          `Giấy phép giám định của bạn trên AgriContract sẽ hết hạn sau ${days} ngày.`,
          ...last,
          '',
          expiry,
          '',
          'Khi giấy phép hết hạn, bạn không còn được giao việc giám định mới. Nếu',
          'đã gia hạn giấy phép, hãy gửi bản mới cho bộ phận vận hành AgriContract',
          'để cập nhật hạn.',
        ]
      : [
          `Giấy phép giám định của một giám định viên sẽ hết hạn sau ${days} ngày.`,
          ...last,
          '',
          `Giám định viên:  ${command.inspectorUserId}`,
          expiry,
          '',
          'Khi giấy phép hết hạn, giám định viên này không còn được giao việc',
          'giám định mới, và số giám định viên đủ điều kiện giảm đi. Nếu đã có',
          'giấy phép gia hạn, hãy đối chiếu rồi nhập hạn mới trong trang quản trị.',
        ];
  return [...lines, ''].join('\n');
}
