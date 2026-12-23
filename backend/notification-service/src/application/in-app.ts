/*
 * In-app notifications (design §11, D147): which email types also land on the
 * recipient's bell, and which email group a user may switch off.
 */

/** §11.2: the notificationTypes shown on the bell. Everything else is email only. */
export const IN_APP_TYPES: ReadonlySet<string> = new Set([
  // contract
  'CONTRACT_OFFER_RECEIVED',
  'CONTRACT_TERMS_REVISED',
  'CONTRACT_SIGNATURE_RECORDED',
  'CONTRACT_ANCHOR',
  'CONTRACT_ACTIVATED',
  'CONTRACT_ACTIVATION_FAILED',
  'ACTIVATION_CANCEL_REQUESTED',
  'CONTRACT_FINAL_PDF',
  'OFFER_WITHDRAWN',
  'MUTUAL_TERMINATION_PROPOSED',
  'MUTUAL_REPLACEMENT_PROPOSED',
  'CONTRACT_MUTUAL_TERMINATION',
  'CONTRACT_TERMINATED_FOR_BREACH',
  'CONTRACT_MUTUAL_REPLACEMENT',
  'CONTRACT_TERMINATED_FOR_FORCE_MAJEURE',
  'CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE',
  'CONTRACT_COMPLETED',
  // delivery
  'MILESTONE_FUNDING_REMINDER',
  'MILESTONE_FUNDING_FAILED',
  'MILESTONE_FUNDING_CURE_DEADLINE',
  'MILESTONE_WEIGHED',
  'MILESTONE_BUYER_RECEIVE_REMINDER',
  'MILESTONE_CONFIRMED',
  'MILESTONE_ANCHOR',
  'MILESTONE_LEVEL2_OPTOUT_REQUESTED',
  'MILESTONE_PROVISIONAL_LEVEL2',
  // dispute
  'MILESTONE_FLAGGED',
  'MILESTONE_FORCE_MAJEURE',
  'BREACH_NOTICE',
  'REMEDY_FINALIZED',
  'MILESTONE_PENALTY',
  'LEVEL1_5_INSPECTOR_ASSIGNED',
  'LEVEL1_5_INSPECTOR_CANCELLED',
  // account, plot, category
  'USER_KYC_RESULT',
  'PLOT_EVIDENCE_REQUESTED',
  'CATEGORY_APPROVED',
  'CATEGORY_REJECTED',
  'LISTING_MODERATION',
]);

export const EMAIL_GROUPS = [
  'contract',
  'delivery',
  'dispute',
  'money',
] as const;
export type EmailGroup = (typeof EMAIL_GROUPS)[number];

/** NotificationPreferences.email: false switches that group's emails off. */
export type EmailPreferences = Record<EmailGroup, boolean>;

/** No row yet: every group on (§11.3). */
export const DEFAULT_EMAIL_PREFERENCES: EmailPreferences = {
  contract: true,
  delivery: true,
  dispute: true,
  money: true,
};

/**
 * §11.4: the group of each email a user may switch off. A type not listed
 * here is always sent: OTPs, legal and evidence mails, mails with a deadline,
 * and every type outside the four groups.
 */
const GROUP_OF: Readonly<Record<string, EmailGroup>> = {
  CONTRACT_OFFER_RECEIVED: 'contract',
  CONTRACT_TERMS_REVISED: 'contract',
  CONTRACT_SIGNATURE_RECORDED: 'contract',
  CONTRACT_ACTIVATED: 'contract',
  CONTRACT_COMPLETED: 'contract',
  MILESTONE_WEIGHED: 'delivery',
  MILESTONE_CONFIRMED: 'delivery',
  MILESTONE_FUNDING_REMINDER: 'delivery',
  MILESTONE_FLAGGED: 'dispute',
  MILESTONE_FORCE_MAJEURE: 'dispute',
  MILESTONE_PENALTY: 'dispute',
  LEVEL1_5_INSPECTOR_ASSIGNED: 'dispute',
  LEVEL1_5_INSPECTOR_CANCELLED: 'dispute',
  MILESTONE_FUNDING_FAILED: 'money',
  MILESTONE_PROVISIONAL_LEVEL2: 'money',
};

export const emailGroupOf = (notificationType: string): EmailGroup | null =>
  GROUP_OF[notificationType] ?? null;

/** What an email answers, for its in-app row: the command's ids (§11.3). */
export interface NotificationSource {
  eventId: string;
  contractId?: string | null;
  milestoneId?: string | null;
  /**
   * The envelope's occurredAt: the row's created_at, so the bell shows when
   * the fact happened, not when it was consumed. Absent only for the flat
   * Phase 1 events, which carry none: the row then takes the consume time.
   */
  occurredAt?: string;
}

/** One row of `in_app_notification`. */
export interface InAppNotification {
  notificationId: string;
  recipientUserId: string;
  notificationType: string;
  eventId: string;
  contractId: string | null;
  milestoneId: string | null;
  createdAt: Date;
}

/** §11.5: what the recipient's open sockets receive. */
export type InAppPush =
  | {
      kind: 'NOTIFICATION';
      notificationId: string;
      type: string;
      contractId: string | null;
      milestoneId: string | null;
      createdAt: string;
      unreadCount: number;
    }
  | { kind: 'UNREAD_COUNT'; unreadCount: number };
