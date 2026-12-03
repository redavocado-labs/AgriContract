import type {
  StaffAccountChangedRequestedCommand,
  StaffAction,
  StaffRole,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.staff_account_changed_requested` -> "a staff account was
 * created / locked / unlocked" (D141, user-service design §13), to every
 * ADMIN but the one who did it. Phase 2 does not stop one ADMIN from
 * creating fake staff accounts to propose and approve alone; it makes it
 * impossible to hide: each change is in the audit chain and mailed to the
 * other ADMINs. So every recipient is tried even if the email to one fails,
 * and any role but ADMIN refuses the command before anyone is mailed.
 *
 * The command carries ids, not names or addresses: the email names the
 * accounts by id, which the ADMIN looks up in the admin pages.
 */

const KIND = COMMAND_KINDS.staffAccountChanged;

const SUBJECTS: Record<StaffAction, string> = {
  CREATED: '[AgriContract] Một tài khoản nhân viên vừa được tạo',
  LOCKED: '[AgriContract] Một tài khoản nhân viên vừa bị khoá',
  UNLOCKED: '[AgriContract] Một tài khoản nhân viên vừa được mở khoá',
};

const INTROS: Record<StaffAction, string[]> = {
  CREATED: [
    'Một ADMIN vừa tạo một tài khoản nhân viên trên AgriContract. Người được',
    'tạo nhận mail đặt mật khẩu từ trang đăng nhập; ADMIN không biết mật',
    'khẩu đó.',
  ],
  LOCKED: [
    'Một ADMIN vừa khoá một tài khoản nhân viên trên AgriContract. Tài khoản',
    'bị khoá không đăng nhập được nữa; các việc đang chờ người đó được huỷ',
    'hoặc giao lại cho người khác.',
  ],
  UNLOCKED: [
    'Một ADMIN vừa mở khoá một tài khoản nhân viên trên AgriContract. Những',
    'việc đã huỷ hoặc đã giao lại lúc khoá không được khôi phục.',
  ],
};

/** The role as staff read it, with the code the admin pages show. */
export const STAFF_ROLE_NAMES: Record<StaffRole, string> = {
  OPERATOR: 'vận hành (OPERATOR)',
  ARBITRATOR: 'trọng tài (ARBITRATOR)',
  INSPECTOR: 'giám định viên (INSPECTOR)',
  ADMIN: 'quản trị (ADMIN)',
};

export class NotifyStaffAccountChangedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(command: StaffAccountChangedRequestedCommand): Promise<void> {
    requireRecipientRoles(
      command.eventId,
      KIND.eventType,
      command.recipients,
      ['ADMIN'],
    );
    const body = staffAccountChangedBody(command);

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        SUBJECTS[command.action],
        body,
        recipient.userId,
      ),
    );
  }
}

/** Width the reason is wrapped to; indented by 2, within 76. */
const REASON_WIDTH = 72;

/**
 * The email text of `staff-account-changed/v1`. Changing it is a new
 * template version. The reason is free text: wrapped and indented, never
 * read.
 */
export function staffAccountChangedBody(
  command: StaffAccountChangedRequestedCommand,
): string {
  const reason =
    command.reason === null || command.reason.trim() === ''
      ? ['  (không nêu)']
      : wrap(command.reason.trim(), REASON_WIDTH).map((line) => `  ${line}`);
  return [
    ...INTROS[command.action],
    '',
    `Tài khoản:       ${command.userId}`,
    `Vai trò:         ${STAFF_ROLE_NAMES[command.role]}`,
    `Người thao tác:  ${command.actorUserId}`,
    `Thời điểm:       ${vietnamInstant(new Date(command.occurredAt))}`,
    'Lý do:',
    ...reason,
    '',
    'Bạn nhận thư này vì bạn là ADMIN: mỗi lần tạo, khoá hay mở khoá tài',
    'khoản nhân viên đều được báo cho mọi ADMIN khác và ghi vào chuỗi kiểm',
    'toán. Nếu việc này không đúng, hãy kiểm tra ngay trong trang quản trị và',
    'báo cho các ADMIN khác.',
    '',
  ].join('\n');
}
