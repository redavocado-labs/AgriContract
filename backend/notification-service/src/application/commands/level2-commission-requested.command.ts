import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

/** The contract's `contractContext.commodity` enum. */
export const LEVEL2_COMMODITIES = ['COFFEE'] as const;
export type Level2Commodity = (typeof LEVEL2_COMMODITIES)[number];

/** The contract's `contractContext.issueType` enum: what the dispute is about. */
export const LEVEL2_ISSUE_TYPES = ['QUANTITY', 'QUALITY'] as const;
export type Level2IssueType = (typeof LEVEL2_ISSUE_TYPES)[number];

/** The contract's `contractContext.contestedByRole` enum: who chose Level 2. */
export const LEVEL2_CONTESTING_ROLES = ['BUYER', 'SELLER'] as const;
export type Level2ContestingRole = (typeof LEVEL2_CONTESTING_ROLES)[number];

/** The closed `contractContext` object of the command. */
export interface Level2ContractContext {
  commodity: Level2Commodity;
  issueType: Level2IssueType;
  contestedByRole: Level2ContestingRole;
}

/**
 * `notification.level2_commission_requested`
 * (notification-commands.yaml `level2CommissionRequested`, D114/D115),
 * published by inspection-service when it creates a Level 2 commission: the
 * party found at fault contested a decision based on a Level 1.5 report and
 * chose the Level 2 organisation the signed contract names.
 *
 * `recipients` holds exactly three entries, in the publisher's order: one
 * INSPECTOR with `userId` null (the organisation, its request email from the
 * ADMIN allowlist), one BUYER and one SELLER with their platform ids. The
 * parser dead-letters any other set, and names the three here for the
 * template: the organisation's mail quotes both party addresses.
 *
 * `eventId` is the envelope's: the dedup key's event (design §5).
 */
export interface Level2CommissionRequestedCommand extends CommandEnvelope {
  commissionId: string;
  contractId: string;
  milestoneId: string;
  /** All three, in the command's order: the order the mails go out in. */
  recipients: NotificationRecipient[];
  inspector: NotificationRecipient & { role: 'INSPECTOR'; userId: null };
  buyer: NotificationRecipient & { role: 'BUYER'; userId: string };
  seller: NotificationRecipient & { role: 'SELLER'; userId: string };
  /** The organisation's name as signed, non-empty. */
  org: string;
  /** The platform mailbox the organisation sends its report to. */
  intakeAddress: string;
  requestedAt: string;
  /** `requestedAt` plus 10 Vietnam business days; always after it. */
  reportDueAt: string;
  contractContext: Level2ContractContext;
}
