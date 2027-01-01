import type { CommandEnvelope } from './command-envelope';

/** How a papers request ended: the contract's `result` enum. */
export const RECOVERY_RESULTS = ['COMPLETED', 'REJECTED'] as const;
export type RecoveryResult = (typeof RECOVERY_RESULTS)[number];

/**
 * `notification.account_recovery_result_requested`
 * (notification-commands.yaml `accountRecoveryResultRequested`, D184),
 * published by user-service (design §14) to the new email the person
 * confirmed before sending the request. It names no account on purpose, so
 * the mail cannot tell whether one matched.
 */
export interface AccountRecoveryResultRequestedCommand extends CommandEnvelope {
  requestId: string;
  recipientEmail: string;
  result: RecoveryResult;
}
