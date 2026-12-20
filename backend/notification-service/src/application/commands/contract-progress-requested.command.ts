import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

/*
 * The three contract-service commands of D147 (notification-commands.yaml
 * `contractOfferReceivedRequested`, `contractSignatureRecordedRequested`,
 * `contractActivatedRequested`; design §4 and §11): they tell a party that
 * the other one acted, by email and on the in-app bell.
 *
 * `eventId` is the envelope's: the dedup key's event (design §5).
 */

/** A contract party: the contracts' `changedBy` / `signedBy` enum. */
export const CONTRACT_PARTIES = ['BUYER', 'SELLER'] as const;
export type ContractParty = (typeof CONTRACT_PARTIES)[number];

/** NEW_OFFER: the buyer sent an offer; TERMS_REVISED: a party saved new terms. */
export const OFFER_CHANGE_REASONS = ['NEW_OFFER', 'TERMS_REVISED'] as const;
export type OfferChangeReason = (typeof OFFER_CHANGE_REASONS)[number];

/** To the other party only (not the one who sent or revised). */
export interface ContractOfferReceivedRequestedCommand extends CommandEnvelope {
  contractId: string;
  recipients: NotificationRecipient[];
  reason: OfferChangeReason;
  changedBy: ContractParty;
  changedAt: string;
  /** SHA-256 of the canonical terms now on offer, 64 lowercase hex characters. */
  signedContentHash: string;
}

/** Only for the first signature, to the party that has not signed yet. */
export interface ContractSignatureRecordedRequestedCommand extends CommandEnvelope {
  contractId: string;
  recipients: NotificationRecipient[];
  signedBy: ContractParty;
  signedAt: string;
  signedContentHash: string;
}

/** To both parties when the contract turns ACTIVE (after escrow.deposit_locked). */
export interface ContractActivatedRequestedCommand extends CommandEnvelope {
  contractId: string;
  recipients: NotificationRecipient[];
  activatedAt: string;
  firstMilestoneId: string | null;
}
