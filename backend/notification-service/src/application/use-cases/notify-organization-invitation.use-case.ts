import type { OrganizationInvitationRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';
import { PERMISSION_NAMES } from './notify-organization-authority-notice.use-case';

/*
 * `notification.organization_invitation_requested` -> the invited address
 * (D132, user-service design §10.6). The person may have no account yet: they
 * accept by signing in, or registering, with this very address before the
 * invitation expires (7 days), and never retype the tax code or the business
 * registration. An invitation grants TRADE, and ADMINISTER when the legal
 * representative invites, but never SIGN; the mail says so, as that is what
 * an invitation forged to look like a signing authority would hide.
 */

const KIND = COMMAND_KINDS.organizationInvitation;

const SUBJECT = '[AgriContract] Lời mời tham gia tổ chức';

/** Width the organisation name is wrapped to; indented by 2, within 76. */
const NAME_WIDTH = 72;

export class NotifyOrganizationInvitationUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly webAppUrl: string,
  ) {}

  async execute(
    command: OrganizationInvitationRequestedCommand,
  ): Promise<void> {
    await this.sender.send(
      command.eventId,
      KIND,
      command.recipientEmail,
      SUBJECT,
      organizationInvitationBody(command, this.webAppUrl),
    );
  }
}

/**
 * The email text of `org-invitation/v1`. Changing it is a new template
 * version: rows already written name the text they sent.
 */
export function organizationInvitationBody(
  command: OrganizationInvitationRequestedCommand,
  webAppUrl: string,
): string {
  const name = command.organizationName.replace(/\s+/g, ' ').trim();
  const permissions = [...new Set(command.permissions)].map(
    (p) => PERMISSION_NAMES[p],
  );
  return [
    'Bạn được mời tham gia tổ chức sau trên AgriContract:',
    '',
    ...(name === '' ? ['(chưa có tên)'] : wrap(name, NAME_WIDTH)).map(
      (line) => `  ${line}`,
    ),
    '',
    permissions.length === 0
      ? 'Quyền được mời: chỉ xem dữ liệu của tổ chức'
      : `Quyền được mời: ${permissions.join(', ')}`,
    'Lời mời hết hạn lúc:',
    vietnamInstant(new Date(command.expiresAt)),
    '',
    'Để chấp nhận, hãy đăng nhập AgriContract bằng chính địa chỉ email này',
    '(hoặc đăng ký nếu bạn chưa có tài khoản), rồi mở lời mời:',
    webAppUrl,
    'Bạn không cần nhập lại mã số thuế hay giấy tờ của tổ chức. Lời mời',
    'không bao giờ cấp quyền ký hợp đồng: quyền ký chỉ có qua giấy ủy quyền',
    'được duyệt.',
    '',
    'Nếu bạn không biết tổ chức này, hãy bỏ qua email: không có gì thay đổi',
    'nếu bạn không chấp nhận.',
    '',
  ].join('\n');
}
