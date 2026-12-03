import type {
  ContractStatus,
  Conversation,
  RfqState,
} from '../domain/conversation';
import type { Message } from '../domain/message';

/** What the store keeps about an RFQ, learnt from rfq.* events. */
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
 * locks the conversation row until then.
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

  findContract(contractId: string): Promise<LinkedContract | null>;
  contractsOf(conversationId: string): Promise<LinkedContract[]>;
  linkContract(contract: LinkedContract, now: Date): Promise<void>;
  setContractStatus(
    contractId: string,
    status: ContractStatus,
    now: Date,
  ): Promise<void>;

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
  findListingSeller(listingId: string): Promise<string | null>;
  rememberListing(
    listingId: string,
    sellerOrganizationId: string,
    now: Date,
  ): Promise<void>;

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

export interface RfqSummaryPort {
  /** getRfqSummaryInternal; null when it cannot be read (the field is nullable). */
  latest(rfqId: string): Promise<RfqSummary | null>;
}

export const RFQ_SUMMARY_PORT = Symbol('RFQ_SUMMARY_PORT');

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
