import type {
  ContractStatus,
  Conversation,
  RfqState,
} from '../domain/conversation';
import type { Message, SystemEvent } from '../domain/message';

/** What the store keeps about an RFQ, learnt from rfq.* events; never used as its owner (D150). */
export interface RfqReference {
  rfqId: string;
  buyerOrganizationId: string;
  status: RfqState;
  latestVersion: number;
}

export interface LinkedContract {
  contractId: string;
  conversationId: string;
  status: ContractStatus;
}

/** What one contract.* lifecycle event means here. */
export interface ContractLifecycle {
  contractId: string;
  status: ContractStatus;
  systemEvent: SystemEvent | null;
  /** The envelope's occurredAt: the order parked events are applied in (#1090). */
  occurredAt: Date;
}

export interface StoredMessage extends Message {
  idempotencyKey: string | null;
  requestHash: string | null;
}

export interface MessageRange {
  afterSequence: number | null;
  beforeSequence: number | null;
  limit: number;
}

export interface ConversationFilter {
  rfqId: string | null;
  contractId: string | null;
}

/**
 * conversation.chain_head_recorded (D151): the head of a CONTRACT
 * conversation's hash chain, anchored in audit-service.
 */
export interface ChainHead {
  conversationId: string;
  contractId: string;
  lastSequence: number;
  headHash: string;
  recordedAt: Date;
}

/** A CONTRACT conversation with messages since its last anchor. */
export interface UnanchoredConversation {
  conversationId: string;
  contractId: string;
  lastSequence: number;
}

export interface StaffReadAudit {
  conversationId: string;
  staffUserId: string;
  staffRoles: readonly string[];
  reason: string;
  openDisputeContractIds: readonly string[];
  range: MessageRange;
  readAt: Date;
}

/**
 * Everything the use cases read or write, on one connection. Inside
 * `ConversationStore.inTransaction` the writes commit together; `forUpdate`
 * locks the row until then.
 */
export interface ConversationTx {
  findConversation(
    conversationId: string,
    forUpdate?: boolean,
  ): Promise<Conversation | null>;
  findByRfqAndSeller(
    rfqId: string,
    sellerOrganizationId: string,
    forUpdate?: boolean,
  ): Promise<Conversation | null>;
  conversationsOfRfq(
    rfqId: string,
    forUpdate?: boolean,
  ): Promise<Conversation[]>;
  /** Inserts it, or answers DUPLICATE when (rfqId, seller) already has one. */
  insertConversation(
    conversation: Conversation,
  ): Promise<'INSERTED' | 'DUPLICATE'>;
  updateConversation(
    conversationId: string,
    patch: Partial<
      Pick<
        Conversation,
        'sellerVisible' | 'status' | 'lastSequence' | 'lastMessageAt'
      >
    >,
    now: Date,
  ): Promise<void>;

  /** `forUpdate` also keeps a contract not linked yet from being linked until this transaction ends. */
  findContract(
    contractId: string,
    forUpdate?: boolean,
  ): Promise<LinkedContract | null>;
  contractsOf(conversationId: string): Promise<LinkedContract[]>;
  linkContract(contract: LinkedContract, now: Date): Promise<void>;
  setContractStatus(
    contractId: string,
    status: ContractStatus,
    now: Date,
  ): Promise<void>;

  /** Keeps an event of a contract not linked yet, for its contract.created (#985). */
  parkContractEvent(event: ContractLifecycle, now: Date): Promise<void>;
  /** Removes and returns the parked events of a contract this transaction has linked, by occurredAt. */
  takeParkedContractEvents(contractId: string): Promise<ContractLifecycle[]>;
  /** Drops the events parked before `before`; answers how many. */
  purgeParkedContractEvents(before: Date): Promise<number>;

  findMessage(
    conversationId: string,
    sequence: number,
  ): Promise<StoredMessage | null>;
  findMessageByIdempotencyKey(
    conversationId: string,
    senderUserId: string,
    idempotencyKey: string,
  ): Promise<StoredMessage | null>;
  insertMessage(message: StoredMessage): Promise<void>;
  /** Ascending sequence order, as listConversationMessages describes. */
  messages(conversationId: string, range: MessageRange): Promise<Message[]>;

  findRfq(rfqId: string): Promise<RfqReference | null>;
  /** Keeps the highest version; CLOSED never goes back to OPEN. */
  rememberRfq(rfq: RfqReference, now: Date): Promise<void>;

  readMarker(conversationId: string, userId: string): Promise<number>;
  /** Moves the marker forward only. */
  moveReadMarker(
    conversationId: string,
    userId: string,
    lastReadSequence: number,
    now: Date,
  ): Promise<void>;
  /** Messages after the user's marker that someone else sent. */
  unreadIn(conversationId: string, userId: string): Promise<number>;
  /** Same, across the conversations the organization may see. */
  unreadTotal(organizationId: string, userId: string): Promise<number>;
  /** An RFQ_UPDATED message after the user's marker. */
  rfqUpdatedSinceRead(conversationId: string, userId: string): Promise<boolean>;

  /** Visible to the organization (sellers only once sellerVisible), latest message first. */
  conversationsOf(
    organizationId: string,
    filter: ConversationFilter,
    page: number,
    size: number,
  ): Promise<{ content: Conversation[]; total: number }>;
  conversationsOfContract(contractId: string): Promise<Conversation[]>;

  insertStaffReadAudit(audit: StaffReadAudit): Promise<void>;

  /** CONTRACT conversations whose last_sequence is past their last anchor, at most `limit`. */
  unanchored(limit: number): Promise<UnanchoredConversation[]>;
  /**
   * Writes conversation.chain_head_recorded to the outbox and moves the
   * conversation's anchor to `head.lastSequence`, in this transaction.
   */
  recordChainHead(head: ChainHead): Promise<void>;
}

export interface ConversationStore {
  inTransaction<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T>;
  /** Reads outside a transaction. */
  read<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T>;
}

export const CONVERSATION_STORE = Symbol('CONVERSATION_STORE');

/** user-service OrganizationMembershipInternal (golden-flow-api.yaml). */
export interface Membership {
  userId: string;
  organizationId: string;
  organizationName: string | null;
  tradingRole: 'BUYER' | 'SELLER';
  organizationStatus: 'PENDING_REVIEW' | 'VERIFIED' | 'REJECTED' | 'SUSPENDED';
  lockedUntil: Date | null;
  permissions: readonly string[];
  suspended: boolean;
}

export interface MembershipPort {
  /**
   * The caller's membership, or null when user-service has none (404).
   * `fresh` skips the short cache: required for writes (the contract allows
   * the cache for read checks only). Throws DependencyUnavailableError.
   */
  find(userId: string, options: { fresh: boolean }): Promise<Membership | null>;
}

export const MEMBERSHIP_PORT = Symbol('MEMBERSHIP_PORT');

export interface DisputeStatusPort {
  /** getContractDisputeStatus; throws DependencyUnavailableError (fail-closed). */
  isOpen(contractId: string): Promise<boolean>;
}

export const DISPUTE_STATUS_PORT = Symbol('DISPUTE_STATUS_PORT');

/** RfqSummary of supplementary-services-api.yaml, as rfq-service sends it. */
export type RfqSummary = Record<string, unknown> & { rfqId: string };

/** The RFQ's owner and state, from getRfqSummaryInternal (D150). */
export interface RfqOwner {
  buyerOrganizationId: string;
  status: string;
}

export interface RfqSummaryPort {
  /** getRfqSummaryInternal; null when it cannot be read (the field is nullable). */
  latest(rfqId: string): Promise<RfqSummary | null>;
  /**
   * getRfqSummaryInternal for the owner check (D150): null when rfq-service
   * has no such RFQ; throws DependencyUnavailableError otherwise (fail-closed).
   */
  owner(rfqId: string): Promise<RfqOwner | null>;
}

export const RFQ_SUMMARY_PORT = Symbol('RFQ_SUMMARY_PORT');

export interface ListingOwnerPort {
  /**
   * getListingOwnerInternal (product-service, D150): the seller organization,
   * or null when there is no such listing. Throws DependencyUnavailableError
   * (fail-closed).
   */
  sellerOf(listingId: string): Promise<string | null>;
}

export const LISTING_OWNER_PORT = Symbol('LISTING_OWNER_PORT');

/** What the websocket pushes (design §3): ids only, never content. */
export interface MessagePush {
  conversationId: string;
  messageId: string;
  sequence: number;
  /** Organizations that may see the message. */
  audience: readonly string[];
}

export interface PushPort {
  publish(push: MessagePush): void;
}

export const PUSH_PORT = Symbol('PUSH_PORT');

export interface Clock {
  now(): Date;
}

export interface IdGenerator {
  newId(): string;
}

export const CLOCK = Symbol('CLOCK');
export const ID_GENERATOR = Symbol('ID_GENERATOR');
