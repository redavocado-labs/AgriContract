import type {
  AccountRecoveryNoticeRequestedCommand,
  NotificationRecipient,
  RecoveryStage,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.account_recovery_notice_requested` (D141, user-service
 * design §14), to the account's old email and the other members of its
 * organisation. The point is that whoever still holds the old email can stop
 * a recovery they did not ask for: a fraudster with fake papers or a
 * re-issued SIM does not hold it. The recipient whose userId is the account
 * reads "your account"; the other members read "a member's account".
 *
 * Recovery is for BUYER and SELLER accounts only (staff are recreated by an
 * ADMIN), so any other recipient role refuses the command. Every recipient
 * is tried even if the email to one fails.
 *
 * The "Không phải tôi" link of REQUESTED opens
 * `{WEB_APP_URL}/account-recovery/objection?requestId=…&token=…`, the page
 * that calls objectAccountRecovery. Without a token or a request id there
 * is nothing to link, and the email says to tell the operators instead.
 */

const KIND = COMMAND_KINDS.accountRecoveryNotice;

export const OBJECTION_PATH = '/account-recovery/objection';

const SUBJECTS: Record<RecoveryStage, string> = {
  REQUESTED: '[AgriContract] Có yêu cầu khôi phục tài khoản',
  STOPPED: '[AgriContract] Yêu cầu khôi phục tài khoản đã dừng',
  COMPLETED: '[AgriContract] Tài khoản đã được khôi phục',
  RECOVERED_BY_PHONE: '[AgriContract] Email của tài khoản đã được đổi',
};

export class NotifyAccountRecoveryNoticeUseCase {
  constructor(
    private readonly sender: NotificationSender,
    private readonly webAppUrl: string,
  ) {}

  async execute(command: AccountRecoveryNoticeRequestedCommand): Promise<void> {
    requireRecipientRoles(command.eventId, KIND.eventType, command.recipients, [
      'BUYER',
      'SELLER',
    ]);

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        SUBJECTS[command.stage],
        accountRecoveryNoticeBody(command, recipient, this.webAppUrl),
        recipient.userId,
      ),
    );
  }
}

const TELL_OPERATORS = 'hãy báo ngay cho bộ phận vận hành AgriContract.';

/**
 * The email text of `account-recovery-notice/v1`, per stage and per reader
 * (the account itself, or another member). Changing it is a new template
 * version. The link is the only line that may pass 76 characters.
 */
export function accountRecoveryNoticeBody(
  command: AccountRecoveryNoticeRequestedCommand,
  recipient: NotificationRecipient,
  webAppUrl: string,
): string {
  const own = recipient.userId === command.userId;
  /** "<prefix> tài khoản … của bạn / của một thành viên trong tổ chức của bạn". */
  const account = (prefix: string): string[] =>
    own
      ? [`${prefix} tài khoản AgriContract của bạn`]
      : [
          `${prefix} tài khoản AgriContract của một thành viên`,
          'trong tổ chức của bạn',
        ];
  const accountLine = own ? [] : ['', `Tài khoản:       ${command.userId}`];
  const notYou = own
    ? 'Nếu bạn không yêu cầu việc này,'
    : 'Nếu thành viên này không yêu cầu việc này,';

  let lines: string[];
  switch (command.stage) {
    case 'REQUESTED': {
      const link =
        command.requestId !== null &&
        command.objectionLinkToken !== null &&
        command.objectionLinkToken.trim() !== ''
          ? `${webAppUrl}${OBJECTION_PATH}?requestId=${command.requestId}&token=${encodeURIComponent(command.objectionLinkToken)}`
          : null;
      lines = [
        ...account('Có người vừa yêu cầu khôi phục'),
        'bằng giấy tờ tùy thân, để đổi email hoặc số điện thoại của tài khoản.',
        'Bộ phận vận hành đã đối chiếu giấy tờ.',
        ...accountLine,
        '',
        ...(command.waitUntil === null
          ? [
              'Nếu không ai phản đối trong 2 ngày làm việc, thông tin liên hệ mới có',
              'hiệu lực.',
            ]
          : [
              'Nếu không ai phản đối, thông tin liên hệ mới có hiệu lực lúc:',
              vietnamInstant(new Date(command.waitUntil)),
            ]),
        'Trong thời gian chờ, tài khoản không ký được hợp đồng.',
        '',
        ...(link === null
          ? [notYou, TELL_OPERATORS]
          : [
              `${notYou} hãy bấm "Không phải tôi" để dừng`,
              'yêu cầu ngay:',
              link,
            ]),
      ];
      break;
    }
    case 'STOPPED':
      lines = [
        ...account('Yêu cầu khôi phục'),
        'đã dừng, vì có người báo "Không phải tôi". Bộ phận vận hành sẽ xem lại',
        'yêu cầu. Thông tin liên hệ của tài khoản giữ nguyên.',
        ...accountLine,
      ];
      break;
    case 'COMPLETED':
      lines = [
        ...account('Yêu cầu khôi phục'),
        'đã hoàn tất: không ai phản đối trong thời gian chờ, nên thông tin liên',
        'hệ mới của tài khoản đã có hiệu lực.',
        ...accountLine,
        '',
        notYou,
        TELL_OPERATORS,
      ];
      break;
    case 'RECOVERED_BY_PHONE':
      lines = [
        ...account('Email của'),
        'vừa được đổi sang một địa chỉ mới, sau khi xác minh bằng mã OTP gửi',
        'tới số điện thoại đã xác minh của tài khoản.',
        ...accountLine,
        '',
        notYou,
        'có thể số điện thoại đã bị chiếm (làm lại SIM): hãy báo ngay cho nhà',
        'mạng và bộ phận vận hành AgriContract.',
      ];
      break;
  }
  if (own && command.stage === 'RECOVERED_BY_PHONE') {
    lines.push('', 'Email này không còn dùng để đăng nhập AgriContract.');
  }
  return [...lines, ''].join('\n');
}
