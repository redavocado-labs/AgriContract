import type { ReconciliationMismatchRequestedCommand } from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { requireRecipientRoles, sendToEach } from './staff-recipients';

/*
 * `notification.reconciliation_mismatch_requested` -> "the ledger of this
 * contract does not match its anchored audit record" (design §4; bank
 * design §5b.1). The reconciliation job has no write access: nothing is
 * corrected automatically, and the only correction is a reversal entry
 * with its attribution.
 *
 * Admin only: any other role refuses the command before anyone is mailed.
 * `mismatchSummary` is a free object: shown whole, no field read from it.
 */

const KIND = COMMAND_KINDS.reconciliationMismatch;

const ROLES = ['ADMIN'] as const;

export class NotifyReconciliationMismatchUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own; every
   * recipient is tried even if the email to one fails, and the first
   * failure is rethrown so the redelivery retries only the unsent ones.
   */
  async execute(
    command: ReconciliationMismatchRequestedCommand,
  ): Promise<void> {
    requireRecipientRoles(
      command.eventId,
      KIND.eventType,
      command.recipients,
      ROLES,
    );
    const subject = `[AgriContract] Sổ tiền không khớp bản ghi kiểm toán: hợp đồng ${command.contractId}`;
    const body = reconciliationMismatchBody(command);

    await sendToEach(command.recipients, (recipient) =>
      this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        body,
        recipient.userId,
      ),
    );
  }
}

/**
 * The email text of `reconciliation-mismatch/v2`. Changing it is a new
 * template version: rows already written name the text they sent.
 */
export function reconciliationMismatchBody(
  command: ReconciliationMismatchRequestedCommand,
): string {
  return [
    'Đối soát sổ tiền phát hiện sổ ngân hàng của hợp đồng',
    `${command.contractId} không khớp số tiền trong`,
    'bản ghi kiểm toán đã neo của hợp đồng.',
    '',
    'Không có gì được tự động sửa. Cách sửa duy nhất là một bút toán đảo',
    'kèm người chịu trách nhiệm. Bên mua và bên bán không được báo qua',
    'email này.',
    '',
    'Kết quả đối soát, đúng như bank-service gửi:',
    JSON.stringify(command.mismatchSummary, null, 2),
    '',
  ].join('\n');
}
