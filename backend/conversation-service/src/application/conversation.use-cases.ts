import { createHash } from 'node:crypto';
import { sideOf, type Conversation } from '../domain/conversation';
import { MAX_TEXT_LENGTH } from '../domain/message';
import { PARTY_ROLES, memberOf, requireRole, type Actor } from './access';
import { appendMessage } from './append-message';
import {
  AccessDeniedError,
  ConversationNotFoundError,
  ListingNotFoundError,
  StateConflictError,
  ValidationError,
} from './errors';
import type {
  Clock,
  ConversationFilter,
  ConversationStore,
  ConversationTx,
  IdGenerator,
  ListingOwnerPort,
  MembershipPort,
  MessagePush,
  MessageRange,
  PushPort,
  RfqSummaryPort,
} from './ports';
import {
  conversationView,
  messageView,
  type ConversationView,
  type MessageView,
} from './views';

/** SendMessageRequest of supplementary-services-api.yaml. */
export type SendMessageRequest =
  { type: 'TEXT'; text: string } | { type: 'LISTING_CARD'; listingId: string };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export const isUuid = (value: unknown): value is string =>
  typeof value === 'string' && UUID.test(value);

/** Validates a parsed JSON body against SendMessageRequest (oneOf, no extra fields). */
export function parseSendMessageRequest(body: unknown): SendMessageRequest {
  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    throw new ValidationError(['body must be a JSON object']);
  }
  const value = body as Record<string, unknown>;
  const allowed =
    value.type === 'TEXT'
      ? ['type', 'text']
      : value.type === 'LISTING_CARD'
        ? ['type', 'listingId']
        : null;
  if (allowed === null) {
    throw new ValidationError(['field "type" must be TEXT or LISTING_CARD']);
  }
  const extra = Object.keys(value).filter((key) => !allowed.includes(key));
  if (extra.length > 0) {
    throw new ValidationError([`unknown field(s): ${extra.join(', ')}`]);
  }
  if (value.type === 'TEXT') {
    const text = value.text;
    // maxLength counts characters (code points), as JSON Schema does.
    if (
      typeof text !== 'string' ||
      text.length === 0 ||
      [...text].length > MAX_TEXT_LENGTH
    ) {
      throw new ValidationError([
        `field "text" must be 1 to ${MAX_TEXT_LENGTH} characters`,
      ]);
    }
    return { type: 'TEXT', text };
  }
  if (!isUuid(value.listingId)) {
    throw new ValidationError(['field "listingId" must be a UUID']);
  }
  return { type: 'LISTING_CARD', listingId: value.listingId.toLowerCase() };
}

/** listConversationMessages: at most one of afterSequence and beforeSequence. */
export function checkRange(range: MessageRange): MessageRange {
  if (range.afterSequence !== null && range.beforeSequence !== null) {
    throw new ValidationError([
      'at most one of afterSequence and beforeSequence',
    ]);
  }
  return range;
}

const requestHash = (request: SendMessageRequest): string =>
  createHash('sha256')
    .update(
      JSON.stringify([
        request.type,
        request.type === 'TEXT' ? request.text : request.listingId,
      ]),
      'utf8',
    )
    .digest('hex');

export interface PageView {
  content: ConversationView[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/**
 * The member routes of design §3–§4: every request checks the caller's
 * organization with user-service, and an organization sees a conversation
 * only as its buyer, or as its seller once the buyer has replied.
 */
export class ConversationUseCases {
  constructor(
    private readonly store: ConversationStore,
    private readonly memberships: MembershipPort,
    private readonly rfqSummaries: RfqSummaryPort,
    private readonly listings: ListingOwnerPort,
    private readonly push: PushPort,
    private readonly clock: Clock,
    private readonly ids: IdGenerator,
  ) {}

  /** subscribeConversationPushes: the organization whose messages the caller's socket receives. */
  async subscriberOrganization(actor: Actor): Promise<string> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    return member.organizationId;
  }

  async list(
    actor: Actor,
    filter: ConversationFilter,
    page: number,
    size: number,
  ): Promise<PageView> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    return this.store.read(async (tx) => {
      const { content, total } = await tx.conversationsOf(
        member.organizationId,
        filter,
        page,
        size,
      );
      const views: ConversationView[] = [];
      for (const conversation of content) {
        views.push(await this.view(tx, conversation, actor.userId));
      }
      return {
        content: views,
        page,
        size,
        totalElements: total,
        totalPages: Math.ceil(total / size),
      };
    });
  }

  async get(actor: Actor, conversationId: string): Promise<ConversationView> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    const view = await this.store.read(async (tx) =>
      this.view(
        tx,
        await this.visible(tx, conversationId, member.organizationId),
        actor.userId,
      ),
    );
    if (view.kind === 'RFQ' && view.rfqId !== null) {
      view.rfqSummary = await this.rfqSummaries.latest(view.rfqId);
    }
    return view;
  }

  async messages(
    actor: Actor,
    conversationId: string,
    range: MessageRange,
  ): Promise<MessageView[]> {
    requireRole(actor, PARTY_ROLES);
    checkRange(range);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    return this.store.read(async (tx) => {
      await this.visible(tx, conversationId, member.organizationId);
      return (await tx.messages(conversationId, range)).map(messageView);
    });
  }

  async unreadCount(actor: Actor): Promise<{ unread: number }> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    return {
      unread: await this.store.read((tx) =>
        tx.unreadTotal(member.organizationId, actor.userId),
      ),
    };
  }

  /** markConversationRead: forward only; a sequence past the last message is refused. */
  async markRead(
    actor: Actor,
    conversationId: string,
    lastReadSequence: number,
  ): Promise<void> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: false,
    });
    await this.store.inTransaction(async (tx) => {
      const conversation = await this.visible(
        tx,
        conversationId,
        member.organizationId,
      );
      if (lastReadSequence > conversation.lastSequence) {
        throw new ValidationError([
          `lastReadSequence is past the last message (${conversation.lastSequence})`,
        ]);
      }
      await tx.moveReadMarker(
        conversationId,
        actor.userId,
        lastReadSequence,
        this.clock.now(),
      );
    });
  }

  /**
   * openRfqConversation: the buyer opens, or gets back, the one RFQ
   * conversation of its RFQ with the organization selling the listing. A
   * conversation the buyer opens is visible to the seller at once (§2.2).
   * The RFQ's and the listing's owners are asked of rfq-service and
   * product-service (D150), fail-closed.
   */
  async openRfqConversation(
    actor: Actor,
    rfqId: string,
    listingId: string,
  ): Promise<{ created: boolean; conversation: ConversationView }> {
    requireRole(actor, ['BUYER']);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: true,
    });
    if (member.tradingRole !== 'BUYER') {
      throw new AccessDeniedError(
        'NOT_RFQ_OWNER',
        'Only the buyer organization of the RFQ opens its conversations',
      );
    }

    const rfq = await this.rfqSummaries.owner(rfqId);
    if (rfq === null || rfq.buyerOrganizationId !== member.organizationId) {
      throw new AccessDeniedError(
        'NOT_RFQ_OWNER',
        `RFQ ${rfqId} does not belong to the caller's organization`,
      );
    }
    const sellerOrganizationId = await this.listings.sellerOf(listingId);
    if (sellerOrganizationId === null) {
      throw new ListingNotFoundError(listingId);
    }
    if (sellerOrganizationId === member.organizationId) {
      throw new StateConflictError(
        'OWN_LISTING',
        'A conversation needs two organizations',
      );
    }

    return this.store.inTransaction(async (tx) => {
      const existing = await tx.findByRfqAndSeller(rfqId, sellerOrganizationId);
      if (existing !== null) {
        return {
          created: false,
          conversation: await this.view(tx, existing, actor.userId),
        };
      }
      // rfq-service says, or a rfq.closed this service has already seen.
      if (
        rfq.status !== 'OPEN' ||
        (await tx.findRfq(rfqId))?.status === 'CLOSED'
      ) {
        throw new StateConflictError('RFQ_NOT_OPEN', `RFQ ${rfqId} is closed`);
      }
      const now = this.clock.now();
      const conversation: Conversation = {
        conversationId: this.ids.newId(),
        buyerOrganizationId: member.organizationId,
        sellerOrganizationId,
        rfqId,
        kind: 'RFQ',
        sellerVisible: true,
        status: 'OPEN',
        lastSequence: 0,
        lastMessageAt: null,
        createdAt: now,
      };
      if ((await tx.insertConversation(conversation)) === 'DUPLICATE') {
        // Opened at the same moment by another request or an introduction:
        // a locking read sees that row, which the transaction's snapshot does not.
        const raced = await tx.findByRfqAndSeller(
          rfqId,
          sellerOrganizationId,
          true,
        );
        if (raced === null) throw new Error('conversation vanished');
        return {
          created: false,
          conversation: await this.view(tx, raced, actor.userId),
        };
      }
      return {
        created: true,
        conversation: await this.view(tx, conversation, actor.userId),
      };
    });
  }

  /**
   * sendConversationMessage (design §3): checks, dedup by Idempotency-Key,
   * the message and its hash in one transaction; the push after the commit.
   * The buyer's first message makes an introduced conversation visible to
   * the seller (§2.2).
   */
  async send(
    actor: Actor,
    conversationId: string,
    idempotencyKey: string,
    request: SendMessageRequest,
  ): Promise<{ replayed: boolean; message: MessageView }> {
    requireRole(actor, PARTY_ROLES);
    const member = await memberOf(this.memberships, this.clock, actor, {
      trade: true,
    });
    const hash = requestHash(request);
    // Asked before the transaction, so no row stays locked during the call (D150).
    const ownsListing =
      request.type === 'LISTING_CARD' &&
      (await this.listings.sellerOf(request.listingId)) ===
        member.organizationId;

    const result = await this.store.inTransaction(async (tx) => {
      const conversation = await this.visible(
        tx,
        conversationId,
        member.organizationId,
        true,
      );
      const side = sideOf(conversation, member.organizationId);

      const earlier = await tx.findMessageByIdempotencyKey(
        conversationId,
        actor.userId,
        idempotencyKey,
      );
      if (earlier !== null) {
        if (earlier.requestHash !== hash) {
          throw new StateConflictError(
            'IDEMPOTENCY_KEY_REUSED',
            'Idempotency-Key was used for another message',
          );
        }
        return { replayed: true, message: earlier, push: null };
      }

      if (conversation.status === 'READ_ONLY') {
        throw new StateConflictError(
          'CONVERSATION_READ_ONLY',
          `Conversation ${conversationId} is read-only`,
        );
      }
      if (request.type === 'LISTING_CARD') {
        if (side !== 'SELLER') {
          throw new AccessDeniedError(
            'LISTING_NOT_OWNED',
            'Only the seller organization attaches its own listing',
          );
        }
        if (!ownsListing) {
          throw new AccessDeniedError(
            'LISTING_NOT_OWNED',
            'Only the seller organization attaches its own listing',
          );
        }
      }

      const now = this.clock.now();
      if (side === 'BUYER' && !conversation.sellerVisible) {
        conversation.sellerVisible = true;
        await tx.updateConversation(
          conversationId,
          { sellerVisible: true },
          now,
        );
      }
      const appended = await appendMessage(
        tx,
        this.ids,
        conversation,
        {
          type: request.type,
          senderUserId: actor.userId,
          senderOrganizationId: member.organizationId,
          text: request.type === 'TEXT' ? request.text : null,
          listingId: request.type === 'LISTING_CARD' ? request.listingId : null,
          systemEvent: null,
          contractId: null,
          rfqVersion: null,
          matchScore: null,
        },
        now,
        { key: idempotencyKey, requestHash: hash },
      );
      return { replayed: false, ...appended };
    });

    if (result.push !== null) this.publish([result.push]);
    return { replayed: result.replayed, message: messageView(result.message) };
  }

  private publish(pushes: readonly MessagePush[]): void {
    for (const push of pushes) this.push.publish(push);
  }

  /** The conversation if the organization may see it; 404 otherwise. */
  private async visible(
    tx: ConversationTx,
    conversationId: string,
    organizationId: string,
    forUpdate = false,
  ): Promise<Conversation> {
    const conversation = await tx.findConversation(conversationId, forUpdate);
    if (
      conversation === null ||
      sideOf(conversation, organizationId) === null
    ) {
      throw new ConversationNotFoundError(conversationId);
    }
    return conversation;
  }

  private view(
    tx: ConversationTx,
    conversation: Conversation,
    userId: string,
  ): Promise<ConversationView> {
    return viewOf(tx, conversation, userId);
  }
}

/**
 * ConversationResponse of a conversation, with its contract. For a member
 * (userId) also the last message preview, unread count and RFQ banner; staff
 * (null) get metadata only, never message text (listConversationsForStaff).
 */
export async function viewOf(
  tx: ConversationTx,
  conversation: Conversation,
  userId: string | null,
): Promise<ConversationView> {
  const id = conversation.conversationId;
  const [contract] = await tx.contractsOf(id);
  const [lastMessage] =
    userId === null || conversation.lastSequence === 0
      ? []
      : await tx.messages(id, {
          afterSequence: conversation.lastSequence - 1,
          beforeSequence: null,
          limit: 1,
        });
  return conversationView(conversation, {
    contractId: contract?.contractId ?? null,
    lastMessage: lastMessage ?? null,
    unread: userId === null ? 0 : await tx.unreadIn(id, userId),
    rfqUpdatedSinceLastRead:
      userId !== null &&
      conversation.kind === 'RFQ' &&
      (await tx.rfqUpdatedSinceRead(id, userId)),
  });
}
