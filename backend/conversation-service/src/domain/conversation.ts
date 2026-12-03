/**
 * Conversation rules of conversation-service-phase2-design.md §2 (D131, D132).
 * Pure: no I/O.
 */

export const ORIGINS = ['RFQ', 'DIRECT_OFFER'] as const;
export type Origin = (typeof ORIGINS)[number];

export type ConversationStatus = 'OPEN' | 'READ_ONLY';

/** Always shown in the chat frame (ConversationResponse.bindingNotice). */
export const BINDING_NOTICE = 'Chỉ điều khoản trong hợp đồng có hiệu lực';

export interface Conversation {
  conversationId: string;
  buyerOrganizationId: string;
  sellerOrganizationId: string;
  rfqId: string | null;
  origin: Origin;
  /** false while an automatic introduction waits for the buyer's first reply (§2.2). */
  sellerVisible: boolean;
  status: ConversationStatus;
  lastSequence: number;
  lastMessageAt: Date | null;
  createdAt: Date;
}

/** The contract states conversation-service tracks, from contract.* events. */
export const CONTRACT_STATUSES = [
  'OFFERED',
  'SIGNED',
  'ACTIVE',
  'SETTLED',
  'WITHDRAWN',
  'TERMINATED',
  'SUPERSEDED',
  'ACTIVATION_FAILED',
] as const;
export type ContractStatus = (typeof CONTRACT_STATUSES)[number];

/** Final states of design §2.1. */
export const TERMINAL_CONTRACT_STATUSES: readonly ContractStatus[] = [
  'SETTLED',
  'WITHDRAWN',
  'TERMINATED',
  'SUPERSEDED',
  'ACTIVATION_FAILED',
];

export const isTerminal = (status: ContractStatus): boolean =>
  TERMINAL_CONTRACT_STATUSES.includes(status);

const RANK: Record<ContractStatus, number> = {
  OFFERED: 0,
  SIGNED: 1,
  ACTIVE: 2,
  SETTLED: 3,
  WITHDRAWN: 3,
  TERMINATED: 3,
  SUPERSEDED: 3,
  ACTIVATION_FAILED: 3,
};

/**
 * The status a contract moves to on an event. Events may arrive out of order
 * (separate queues), so a state never moves back, and a final state is never
 * replaced by another.
 */
export function nextContractStatus(
  current: ContractStatus,
  seen: ContractStatus,
): ContractStatus {
  return RANK[seen] > RANK[current] ? seen : current;
}

export type RfqState = 'OPEN' | 'CLOSED';

/**
 * Design §2.1: READ_ONLY once every linked contract is final AND the
 * conversation has no RFQ or its RFQ is CLOSED. With no contract at all the
 * conversation stays OPEN: closing an RFQ keeps its conversations open and
 * offers can still be sent from them (closeRfq). An RFQ this service has
 * heard nothing about counts as OPEN.
 */
export function conversationStatus(
  contracts: readonly ContractStatus[],
  rfqState: RfqState | null,
  hasRfq: boolean,
): ConversationStatus {
  if (contracts.length === 0 || !contracts.every(isTerminal)) return 'OPEN';
  if (hasRfq && rfqState !== 'CLOSED') return 'OPEN';
  return 'READ_ONLY';
}

export type Side = 'BUYER' | 'SELLER';

/**
 * Which party an organization is in the conversation, if it may see it at
 * all: the seller only once the conversation is visible to it (§2.2).
 */
export function sideOf(
  conversation: Conversation,
  organizationId: string,
): Side | null {
  if (organizationId === conversation.buyerOrganizationId) return 'BUYER';
  if (
    organizationId === conversation.sellerOrganizationId &&
    conversation.sellerVisible
  ) {
    return 'SELLER';
  }
  return null;
}
