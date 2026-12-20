import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

/** The staff roles a staff account holds, exactly one each (user-service design §13). */
export const STAFF_ROLES = [
  'OPERATOR',
  'ARBITRATOR',
  'INSPECTOR',
  'ADMIN',
] as const;
export type StaffRole = (typeof STAFF_ROLES)[number];

export const STAFF_ACTIONS = ['CREATED', 'LOCKED', 'UNLOCKED'] as const;
export type StaffAction = (typeof STAFF_ACTIONS)[number];

/** A staff reason is free text of at most this many characters. */
export const STAFF_REASON_MAX_LENGTH = 1000;

/**
 * `notification.staff_account_changed_requested`
 * (notification-commands.yaml `staffAccountChangedRequested`, D141),
 * published by user-service (design §13): an ADMIN created, locked or
 * unlocked a staff account. Every other ADMIN is told at once, so no ADMIN can
 * quietly create staff accounts to propose and approve alone; `recipients`
 * are those ADMINs, chosen by user-service.
 */
export interface StaffAccountChangedRequestedCommand extends CommandEnvelope {
  userId: string;
  role: StaffRole;
  action: StaffAction;
  actorUserId: string;
  reason: string | null;
  occurredAt: string;
  recipients: NotificationRecipient[];
}
