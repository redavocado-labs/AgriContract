import type { VerifierKeyAnchorRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';

/*
 * `notification.verifier_key_anchor_requested` -> the External Verifier's
 * public key fingerprint, mailed to the verifier itself (design §4; bank
 * design §3.5.6, layer 2). A rotation is only valid when signed with the
 * key in force, and each valid one sends this email, so the verifier holds
 * a copy outside the platform of every key it registered: a key swapped
 * into the platform's config would match neither the anchored audit record
 * nor this email (hash-chain design §4.1).
 *
 * One address, `recipientEmail`, no platform id. The fingerprint is shown
 * as sent: notification-service does not compute it again (design §8).
 */

const KIND = COMMAND_KINDS.verifierKeyAnchor;

const SUBJECT =
  '[AgriContract] Đã đăng ký khoá công khai của External Verifier';

export class NotifyVerifierKeyAnchorUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /** One email, claimed and recorded as every other; a failure rethrows. */
  async execute(command: VerifierKeyAnchorRequestedCommand): Promise<void> {
    await this.sender.send(
      command.eventId,
      KIND,
      command.recipientEmail,
      SUBJECT,
      verifierKeyAnchorBody(command),
    );
  }
}

/**
 * The email text of `verifier-key-anchor/v2`. Changing it is a new template
 * version: rows already written name the text they sent.
 */
export function verifierKeyAnchorBody(
  command: VerifierKeyAnchorRequestedCommand,
): string {
  return [
    'Một khoá công khai đã được đăng ký làm khoá External Verifier của',
    'AgriContract. Dấu vân tay của khoá:',
    '',
    command.publicKeyFingerprint,
    '',
    'Hãy giữ email này: đây là bản lưu của bạn, ngoài nền tảng, về khoá mà',
    'nền tảng hiện tin cậy cho các lệnh khoá và mở khoá khẩn cấp. Mỗi lần',
    'đổi khoá hợp lệ, bạn đều nhận một email như thế này. Nếu đây không phải',
    'dấu vân tay của khoá bạn giữ, khoá đã được đăng ký mà không có bạn: hãy',
    'báo ngay.',
    '',
  ].join('\n');
}
