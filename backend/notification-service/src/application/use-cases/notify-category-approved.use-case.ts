import type { CategoryApprovedCommand } from '../commands';
import type { NotificationSender } from '../notification-sender';
import { PHASE1_KINDS } from '../phase1-notification-kinds';

/*
 * Recipient order and the null rendering ("null", as Java string
 * concatenation) still follow the Java ProcessNotificationUseCaseImpl; the
 * subject and body are its Vietnamese version (D146, `/v2`).
 * test/fixtures/java-templates.json guards them.
 */

const KIND = PHASE1_KINDS.categoryApproved;

export class NotifyCategoryApprovedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  async execute(command: CategoryApprovedCommand): Promise<void> {
    const subject = '[AgriContract] Danh mục đề xuất đã được duyệt';
    const body = `Danh mục "${command.name}" bạn đề xuất đã được duyệt.`;

    await this.sender.send(
      command.eventId,
      KIND,
      command.proposedByEmail,
      subject,
      body,
    );
  }
}
