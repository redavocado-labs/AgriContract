import type {
  ListingModerationAction,
  ListingModerationRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.listing_moderation_requested` -> the seller (D158, product
 * design: OPERATOR suspends a listing). A suspension hides the listing and
 * stops new offers, while offers and contracts already holding quantity go
 * on; an unsuspension puts the listing back as it was. Both quote the
 * OPERATOR's reason. Mails are plain text, so the reason and the product
 * name, both free text, can never become HTML. Also on the in-app bell
 * (notification design §11.2, D161).
 */

const KIND = COMMAND_KINDS.listingModeration;

/** Width the reason is wrapped to; indented by 2, within 76. */
const REASON_WIDTH = 72;

const TEXT: Record<
  ListingModerationAction,
  { subject: (name: string) => string; intro: string[]; at: string }
> = {
  SUSPENDED: {
    subject: (name) => `[AgriContract] Tin đăng "${name}" đang bị tạm ngưng`,
    intro: [
      'Nhân viên vận hành AgriContract đã tạm ngưng một tin đăng của bạn.',
    ],
    at: 'Thời điểm tạm ngưng:',
  },
  UNSUSPENDED: {
    subject: (name) => `[AgriContract] Tin đăng "${name}" đã được bỏ tạm ngưng`,
    intro: [
      'Nhân viên vận hành AgriContract đã bỏ tạm ngưng một tin đăng của bạn.',
    ],
    at: 'Thời điểm bỏ tạm ngưng:',
  },
};

const WHILE_SUSPENDED = [
  'Trong thời gian tạm ngưng:',
  '  - Tin đăng bị ẩn khỏi sàn: người mua không tìm thấy và không xem được.',
  '  - Không ai gửi được đề nghị mới cho tin đăng này.',
  '  - Các đề nghị và hợp đồng đã giữ hàng vẫn tiếp tục như bình thường.',
  '  - Bạn chưa sửa, đóng hay mở bán lại được tin đăng.',
  'Bạn xem trạng thái và lý do tại trang của tin đăng trên AgriContract.',
];

// The command carries no listing status: a listing that was closed or paused
// before the suspension is so again, so nothing more is promised (D158).
const AFTER_UNSUSPENDED = [
  'Tin đăng trở về đúng trạng thái như trước khi bị tạm ngưng.',
  'Bạn xem trạng thái tại trang của tin đăng trên AgriContract.',
];

/**
 * The product name on one line: free text must not break the subject. The
 * contract's minLength 1 lets a blank name through.
 */
const productLabel = (productName: string): string =>
  productName.replace(/\s+/g, ' ').trim() || '(sản phẩm chưa có tên)';

export class NotifyListingModerationUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email, claimed and recorded as every other; a failure rethrows and
   * the redelivery sends it unless it is already SENT.
   */
  async execute(command: ListingModerationRequestedCommand): Promise<void> {
    await this.sender.send(
      command,
      KIND,
      command.recipientEmail,
      listingModerationRequestedSubject(command),
      listingModerationRequestedBody(command),
      command.userId,
    );
  }
}

export function listingModerationRequestedSubject(
  command: ListingModerationRequestedCommand,
): string {
  return TEXT[command.action].subject(productLabel(command.productName));
}

/**
 * The email text of `listing-moderation/v1`. Changing it is a new template
 * version: rows already written name the text they sent. The fixed lines
 * stay within 76 characters; the reason is wrapped to 72.
 */
export function listingModerationRequestedBody(
  command: ListingModerationRequestedCommand,
): string {
  const text = TEXT[command.action];
  return [
    ...text.intro,
    '',
    'Tin đăng:',
    `  ${productLabel(command.productName)}`,
    '',
    'Lý do của nhân viên vận hành:',
    ...wrap(command.reason.trim(), REASON_WIDTH).map((line) =>
      `  ${line}`.trimEnd(),
    ),
    '',
    ...(command.action === 'SUSPENDED' ? WHILE_SUSPENDED : AFTER_UNSUSPENDED),
    '',
    text.at,
    vietnamInstant(new Date(command.occurredAt)),
    '',
  ].join('\n');
}
