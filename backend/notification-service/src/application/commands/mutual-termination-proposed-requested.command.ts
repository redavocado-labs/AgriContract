import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

/** The party who proposed: the contract's `proposedBy` enum. */
export const MUTUAL_TERMINATION_PROPOSERS = ['BUYER', 'SELLER'] as const;
export type MutualTerminationProposer =
  (typeof MUTUAL_TERMINATION_PROPOSERS)[number];

/** Each party may propose at most this many times on one contract (D105). */
export const MUTUAL_TERMINATION_MAX_PROPOSALS = 3;

/**
 * `notification.mutual_termination_proposed_requested`
 * (notification-commands.yaml `mutualTerminationProposedRequested`, D105),
 * published by contract-service once per new proposal to end an ACTIVE
 * contract by mutual agreement (milestone-escrow design §6.5). It goes to the
 * other party only. The proposal lapses at `expiresAt`, 3 Vietnam business
 * days after `proposedAt`, unless that party confirms; there is no refuse
 * button, and no penalty either way.
 *
 * `eventId` is the envelope's: the dedup key's event (design §5). Proposing
 * again while a proposal is open is not a new proposal and publishes nothing.
 */
export interface MutualTerminationProposedRequestedCommand extends CommandEnvelope {
  contractId: string;
  recipients: NotificationRecipient[];
  proposedBy: MutualTerminationProposer;
  proposedAt: string;
  expiresAt: string;
  /** Which of the proposer's 3 proposals this is: 1 to 3. */
  proposalNumber: number;
}
