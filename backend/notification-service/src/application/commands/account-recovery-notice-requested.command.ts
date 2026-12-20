import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

export const RECOVERY_STAGES = [
  'REQUESTED',
  'STOPPED',
  'COMPLETED',
  'RECOVERED_BY_PHONE',
] as const;
export type RecoveryStage = (typeof RECOVERY_STAGES)[number];

/**
 * `notification.account_recovery_notice_requested`
 * (notification-commands.yaml `accountRecoveryNoticeRequested`, D141),
 * published by user-service (design §14) to the account's old email and the
 * other members of its organisation:
 * - REQUESTED: a recovery by identity papers waits 2 business days
 *   (`waitUntil`), and anyone told can stop it ("Không phải tôi",
 *   `objectionLinkToken`);
 * - STOPPED: someone objected; an OPERATOR reviews;
 * - COMPLETED: the wait ended with no objection, the new contacts apply;
 * - RECOVERED_BY_PHONE: the account moved to a new email after a phone OTP.
 */
export interface AccountRecoveryNoticeRequestedCommand extends CommandEnvelope {
  userId: string;
  requestId: string | null;
  stage: RecoveryStage;
  waitUntil: string | null;
  objectionLinkToken: string | null;
  recipients: NotificationRecipient[];
}
