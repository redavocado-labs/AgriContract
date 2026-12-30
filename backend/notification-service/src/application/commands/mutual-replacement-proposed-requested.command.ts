import type { CommandEnvelope } from './command-envelope';
import type { ContractParty } from './contract-progress-requested.command';
import type { NotificationRecipient } from './notification-recipient';

/**
 * `notification.mutual_replacement_proposed_requested`
 * (notification-commands.yaml `mutualReplacementProposedRequested`, D128),
 * published by contract-service once per proposal to replace an ACTIVE
 * contract by a new one (milestone-escrow design §6.6), to the other party
 * only. The proposal lapses at `expiresAt` unless that party confirms.
 */
export interface MutualReplacementProposedRequestedCommand extends CommandEnvelope {
  contractId: string;
  recipients: NotificationRecipient[];
  proposedBy: ContractParty;
  proposedAt: string;
  expiresAt: string;
}
