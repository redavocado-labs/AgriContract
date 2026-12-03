import type {
  OrganizationAuthorityNoticeRequestedCommand,
  OrganizationNoticeType,
  OrganizationPermission,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import type { NotificationKind } from '../../domain/notification-log';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.organization_authority_notice_requested` -> one person (D132,
 * user-service design §10.4, §10.5): a member got an authority, an
 * authorization runs out in 7 or 2 days or has run out, a contract was signed
 * on the organisation's behalf, nobody can sign any more, or a member was
 * removed. The person may be the legal representative, who needs no account:
 * the address comes from the command, never from a user id.
 *
 * The legal representative's notice about an authority still in force
 * carries the "Không phải tôi ủy quyền / Thu hồi ngay" link: the public
 * representative request form of the web app, with the single-use token when
 * user-service sent one (golden-flow-api.yaml `submitRepresentativeRequest`,
 * `noticeToken`). That is how a forged authorization letter gets caught.
 *
 * One kind per noticeType, so the row names the text that was sent. The
 * organisation and member names are quoted as sent; a field the command left
 * out is left out of the mail.
 */

const KINDS: Record<OrganizationNoticeType, NotificationKind> = {
  AUTHORITY_GRANTED: COMMAND_KINDS.organizationAuthorityGranted,
  AUTHORIZATION_EXPIRING_7_DAYS:
    COMMAND_KINDS.organizationAuthorizationExpiring7Days,
  AUTHORIZATION_EXPIRING_2_DAYS:
    COMMAND_KINDS.organizationAuthorizationExpiring2Days,
  AUTHORIZATION_EXPIRED: COMMAND_KINDS.organizationAuthorizationExpired,
  CONTRACT_SIGNED_ON_BEHALF: COMMAND_KINDS.organizationContractSignedOnBehalf,
  NO_SIGNER_LEFT: COMMAND_KINDS.organizationNoSignerLeft,
  MEMBER_REMOVED: COMMAND_KINDS.organizationMemberRemoved,
};

const SUBJECTS: Record<OrganizationNoticeType, string> = {
  AUTHORITY_GRANTED: 'Một thành viên của tổ chức vừa được cấp quyền',
  AUTHORIZATION_EXPIRING_7_DAYS: 'Giấy ủy quyền sẽ hết hạn sau 7 ngày',
  AUTHORIZATION_EXPIRING_2_DAYS: 'Giấy ủy quyền sẽ hết hạn sau 2 ngày',
  AUTHORIZATION_EXPIRED: 'Giấy ủy quyền đã hết hạn',
  CONTRACT_SIGNED_ON_BEHALF: 'Hợp đồng được ký nhân danh tổ chức',
  NO_SIGNER_LEFT: 'Tổ chức không còn người có quyền ký',
  MEMBER_REMOVED: 'Một thành viên đã bị gỡ khỏi tổ chức',
};

const INTROS: Record<OrganizationNoticeType, readonly string[]> = {
  AUTHORITY_GRANTED: [
    'Một thành viên của tổ chức vừa được cấp quyền trên AgriContract theo',
    'giấy ủy quyền đã được duyệt.',
  ],
  AUTHORIZATION_EXPIRING_7_DAYS: [
    'Giấy ủy quyền của một thành viên tổ chức trên AgriContract sẽ hết hạn',
    'sau 7 ngày.',
  ],
  AUTHORIZATION_EXPIRING_2_DAYS: [
    'Giấy ủy quyền của một thành viên tổ chức trên AgriContract sẽ hết hạn',
    'sau 2 ngày.',
  ],
  AUTHORIZATION_EXPIRED: [
    'Giấy ủy quyền của một thành viên tổ chức trên AgriContract đã hết hạn.',
  ],
  CONTRACT_SIGNED_ON_BEHALF: [
    'Một hợp đồng vừa được ký nhân danh tổ chức trên AgriContract.',
  ],
  NO_SIGNER_LEFT: [
    'Tổ chức trên AgriContract không còn thành viên nào có quyền ký.',
  ],
  MEMBER_REMOVED: ['Một thành viên đã bị gỡ khỏi tổ chức trên AgriContract.'],
};

const RENEW = [
  'Khi giấy hết hạn, thành viên này không còn các quyền trên. Để tiếp tục,',
  'hãy nộp giấy ủy quyền mới trên AgriContract trước hạn: giấy mới được',
  'duyệt lại như lần đầu, và trong lúc chờ duyệt thì không ký được.',
];

const MEANINGS: Record<OrganizationNoticeType, readonly string[]> = {
  AUTHORITY_GRANTED: [
    'Từ bây giờ, thành viên này dùng được các quyền trên nhân danh tổ chức,',
    'cho đến khi giấy ủy quyền hết hạn hoặc bị thu hồi.',
  ],
  AUTHORIZATION_EXPIRING_7_DAYS: RENEW,
  AUTHORIZATION_EXPIRING_2_DAYS: RENEW,
  AUTHORIZATION_EXPIRED: [
    'Từ thời điểm đó, thành viên này không còn các quyền trên. Những việc đã',
    'làm khi còn quyền vẫn ràng buộc tổ chức. Để cấp lại quyền, hãy nộp',
    'giấy ủy quyền mới trên AgriContract.',
  ],
  CONTRACT_SIGNED_ON_BEHALF: [
    'Chữ ký này ràng buộc tổ chức, kể cả nếu sau này người ký bị thu hồi',
    'quyền.',
  ],
  NO_SIGNER_LEFT: [
    'Các hạn của hợp đồng vẫn chạy như khi một bên không làm nghĩa vụ: hạn',
    'không dừng lại vì tổ chức không còn người ký. Hãy nộp giấy ủy quyền mới',
    'trên AgriContract để có người ký.',
  ],
  MEMBER_REMOVED: [
    'Thành viên này mất mọi quyền và quyền xem dữ liệu của tổ chức ngay khi',
    'bị gỡ. Những việc đã làm trước đó vẫn giữ nguyên, đứng tên thành viên',
    'này.',
  ],
};

/** The notices about an authority still in force: the legal representative can revoke it. */
const REVOCABLE: ReadonlySet<OrganizationNoticeType> = new Set([
  'AUTHORITY_GRANTED',
  'AUTHORIZATION_EXPIRING_7_DAYS',
  'AUTHORIZATION_EXPIRING_2_DAYS',
  'CONTRACT_SIGNED_ON_BEHALF',
]);

/** The words of user-service design §10.2 for each permission. */
export const PERMISSION_NAMES: Record<OrganizationPermission, string> = {
  TRADE: 'giao dịch',
  SIGN: 'ký',
  ADMINISTER: 'quản trị',
};

/** Path of the web app's public representative request form (§10.5). */
export const REPRESENTATIVE_REQUEST_PATH = '/representative-request';

/** Width a quoted name is wrapped to; indented by 2, within 76. */
const NAME_WIDTH = 72;

export class NotifyOrganizationAuthorityNoticeUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly webAppUrl: string,
  ) {}

  async execute(
    command: OrganizationAuthorityNoticeRequestedCommand,
  ): Promise<void> {
    await this.sender.send(
      command.eventId,
      KINDS[command.noticeType],
      command.recipientContact,
      `[AgriContract] ${SUBJECTS[command.noticeType]}`,
      organizationAuthorityNoticeBody(command, this.webAppUrl),
    );
  }
}

/**
 * The email text of the `org-*` kinds. Changing it is a new template
 * version: rows already written name the text they sent.
 */
export function organizationAuthorityNoticeBody(
  command: OrganizationAuthorityNoticeRequestedCommand,
  webAppUrl: string,
): string {
  const type = command.noticeType;
  const lines: string[] = [...INTROS[type], ''];

  lines.push('Tổ chức:', ...quoted(command.organizationName, 'chưa có tên'));
  if (command.memberName !== null) {
    lines.push('Thành viên:', ...quoted(command.memberName, 'chưa có tên'));
  }
  const permissions = permissionNames(command.permissions);
  if (permissions !== null) lines.push(`Quyền: ${permissions}`);
  if (command.expiresAt !== null) {
    lines.push(
      type === 'AUTHORIZATION_EXPIRED' ? 'Hết hạn lúc:' : 'Hiệu lực đến:',
      vietnamInstant(new Date(command.expiresAt)),
    );
  }
  if (command.contractId !== null) {
    lines.push(`Hợp đồng: ${command.contractId}`);
  }
  if (type === 'NO_SIGNER_LEFT' && command.pendingSigningTasks !== null) {
    lines.push(`Việc đang chờ ký: ${command.pendingSigningTasks}`);
  }
  lines.push('', ...MEANINGS[type], '');

  if (command.recipientKind === 'LEGAL_REPRESENTATIVE') {
    lines.push(
      'Bạn nhận thư này vì bạn là người đại diện theo pháp luật của tổ chức',
      'trên hồ sơ AgriContract.',
    );
    if (REVOCABLE.has(type)) {
      lines.push(
        'Nếu bạn không ủy quyền cho thành viên này, hoặc muốn thu hồi quyền,',
        'hãy báo ngay tại (Không phải tôi ủy quyền / Thu hồi ngay):',
        revokeLink(webAppUrl, command.revokeLinkToken),
      );
    }
  } else {
    lines.push(
      'Xem chi tiết trong trang tổ chức trên AgriContract:',
      webAppUrl,
    );
  }
  lines.push('');
  return lines.join('\n');
}

/** The names of the permissions sent, each once, in the order sent; null when none. */
function permissionNames(
  permissions: readonly OrganizationPermission[],
): string | null {
  const names = [...new Set(permissions)].map((p) => PERMISSION_NAMES[p]);
  return names.length === 0 ? null : names.join(', ');
}

/** A name sent as free text, wrapped and indented; a blank one says so. */
function quoted(text: string, missing: string): string[] {
  const lines = text
    .replace(/\r\n?/g, '\n')
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line !== '')
    .flatMap((line) => wrap(line, NAME_WIDTH));
  return (lines.length === 0 ? [`(${missing})`] : lines).map((l) => `  ${l}`);
}

/**
 * The public form's link, with the notice's token when there is one. A URL
 * line is never wrapped: quoted-printable carries it whole.
 */
function revokeLink(webAppUrl: string, token: string | null): string {
  const base = `${webAppUrl}${REPRESENTATIVE_REQUEST_PATH}`;
  return token === null || token.trim() === ''
    ? base
    : `${base}?noticeToken=${encodeURIComponent(token)}`;
}
