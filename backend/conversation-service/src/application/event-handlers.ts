import {
  conversationStatus,
  nextContractStatus,
  type ContractStatus,
  type Conversation,
} from '../domain/conversation';
import type { SystemEvent } from '../domain/message';
import { appendMessage } from './append-message';
import type { Clock, ConversationTx, IdGenerator, MessagePush } from './ports';

/*
 * What the consumed events do (design §5). Each handler runs inside the
 * consumer's transaction, with the dedup marker of the event, and returns
 * the pushes to send once it has committed.
 */

/** An event that contradicts what this service knows: dead-lettered, a person looks. */
export class InconsistentEventError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'InconsistentEventError';
  }
}

export interface ListingIntroduced {
  introductionId: string;
  rfqId: string;
  rfqVersion: number;
  buyerOrganizationId: string;
  sellerOrganizationId: string;
  listingId: string;
  score: string;
}

export interface ContractCreated {
  contractId: string;
  listingId: string;
  rfqId: string | null;
  conversationId: string | null;
  buyerOrganizationId: string | null;
  sellerOrganizationId: string | null;
}

/** What one contract.* lifecycle event means here. */
export interface ContractLifecycle {
  contractId: string;
  status: ContractStatus;
  systemEvent: SystemEvent | null;
}

export interface RfqUpdated {
  rfqId: string;
  rfqVersion: number;
  buyerOrganizationId: string;
}

export interface RfqClosed {
  rfqId: string;
  buyerOrganizationId: string;
}

export interface TermsRevised {
  contractId: string;
}

const TERMINATION: Record<
  string,
  { status: ContractStatus; systemEvent: SystemEvent | null }
> = {
  // contract.withdrawn says it in the chat (OFFER_WITHDRAWN); this one only moves the state.
  WITHDRAW_OFFER: { status: 'WITHDRAWN', systemEvent: null },
  MUTUAL_REPLACEMENT: {
    status: 'SUPERSEDED',
    systemEvent: 'CONTRACT_TERMINATED',
  },
  ACTIVATION_FAILURE: {
    status: 'ACTIVATION_FAILED',
    systemEvent: 'CONTRACT_TERMINATED',
  },
};

/** contract.terminated by terminationType. */
export function termination(terminationType: string): {
  status: ContractStatus;
  systemEvent: SystemEvent | null;
} {
  return (
    TERMINATION[terminationType] ?? {
      status: 'TERMINATED',
      systemEvent: 'CONTRACT_TERMINATED',
    }
  );
}

const SYSTEM = {
  senderUserId: null,
  senderOrganizationId: null,
  text: null,
  listingId: null,
  rfqVersion: null,
  matchScore: null,
  contractId: null,
} as const;

export class ConversationEventHandlers {
  constructor(
    private readonly clock: Clock,
    private readonly ids: IdGenerator,
  ) {}

  /**
   * rfq.listing_introduced (§2.2): the RFQ–seller conversation, created
   * hidden from the seller if new, gets the AUTO_INTRODUCTION message.
   */
  async listingIntroduced(
    tx: ConversationTx,
    event: ListingIntroduced,
  ): Promise<MessagePush[]> {
    const now = this.clock.now();
    await tx.rememberRfq(
      {
        rfqId: event.rfqId,
        buyerOrganizationId: event.buyerOrganizationId,
        status: 'OPEN',
        latestVersion: event.rfqVersion,
      },
      now,
    );
    await tx.rememberListing(event.listingId, event.sellerOrganizationId, now);

    let conversation = await tx.findByRfqAndSeller(
      event.rfqId,
      event.sellerOrganizationId,
      true,
    );
    if (conversation === null) {
      const created: Conversation = {
        conversationId: this.ids.newId(),
        buyerOrganizationId: event.buyerOrganizationId,
        sellerOrganizationId: event.sellerOrganizationId,
        rfqId: event.rfqId,
        origin: 'RFQ',
        sellerVisible: false,
        status: 'OPEN',
        lastSequence: 0,
        lastMessageAt: null,
        createdAt: now,
      };
      conversation =
        (await tx.insertConversation(created)) === 'INSERTED'
          ? created
          : await tx.findByRfqAndSeller(
              event.rfqId,
              event.sellerOrganizationId,
              true,
            );
      if (conversation === null) throw new Error('conversation vanished');
    }
    if (conversation.buyerOrganizationId !== event.buyerOrganizationId) {
      throw new InconsistentEventError(
        `RFQ ${event.rfqId}: conversation ${conversation.conversationId} has another buyer organization`,
      );
    }

    const { push } = await appendMessage(
      tx,
      this.ids,
      conversation,
      {
        ...SYSTEM,
        type: 'AUTO_INTRODUCTION',
        systemEvent: null,
        listingId: event.listingId,
        rfqVersion: event.rfqVersion,
        matchScore: event.score,
      },
      now,
    );
    return [push];
  }

  /**
   * contract.created: links the contract to the conversation it was offered
   * from, or opens a DIRECT_OFFER conversation for it; says OFFER_SENT.
   */
  async contractCreated(
    tx: ConversationTx,
    event: ContractCreated,
  ): Promise<MessagePush[]> {
    const now = this.clock.now();
    if (event.sellerOrganizationId !== null) {
      await tx.rememberListing(
        event.listingId,
        event.sellerOrganizationId,
        now,
      );
    }
    if ((await tx.findContract(event.contractId)) !== null) return [];

    let conversation: Conversation | null;
    if (event.conversationId !== null) {
      conversation = await tx.findConversation(event.conversationId, true);
      if (conversation === null) {
        throw new InconsistentEventError(
          `contract ${event.contractId}: conversation ${event.conversationId} is unknown`,
        );
      }
      if (
        (event.buyerOrganizationId !== null &&
          event.buyerOrganizationId !== conversation.buyerOrganizationId) ||
        (event.sellerOrganizationId !== null &&
          event.sellerOrganizationId !== conversation.sellerOrganizationId)
      ) {
        throw new InconsistentEventError(
          `contract ${event.contractId}: its parties are not those of conversation ${event.conversationId}`,
        );
      }
    } else {
      if (
        event.buyerOrganizationId === null ||
        event.sellerOrganizationId === null
      ) {
        throw new InconsistentEventError(
          `contract ${event.contractId}: a DIRECT_OFFER conversation needs buyerOrganizationId and sellerOrganizationId (D132)`,
        );
      }
      conversation = {
        conversationId: this.ids.newId(),
        buyerOrganizationId: event.buyerOrganizationId,
        sellerOrganizationId: event.sellerOrganizationId,
        rfqId: null,
        origin: 'DIRECT_OFFER',
        sellerVisible: true,
        status: 'OPEN',
        lastSequence: 0,
        lastMessageAt: null,
        createdAt: now,
      };
      await tx.insertConversation(conversation);
    }

    await tx.linkContract(
      {
        contractId: event.contractId,
        conversationId: conversation.conversationId,
        status: 'OFFERED',
      },
      now,
    );
    await this.refreshStatus(tx, conversation, now);
    const { push } = await appendMessage(
      tx,
      this.ids,
      conversation,
      {
        ...SYSTEM,
        type: 'SYSTEM',
        systemEvent: 'OFFER_SENT',
        contractId: event.contractId,
      },
      now,
    );
    return [push];
  }

  /**
   * contract.signed / activated / withdrawn / terminated / settled /
   * activation_failed: the system message, if the event has one, and the
   * READ_ONLY rule again. A contract this service never linked (created
   * before it ran) is ignored.
   */
  async contractLifecycle(
    tx: ConversationTx,
    event: ContractLifecycle,
  ): Promise<MessagePush[]> {
    const link = await tx.findContract(event.contractId);
    if (link === null) return [];
    const conversation = await tx.findConversation(link.conversationId, true);
    if (conversation === null) throw new Error('conversation vanished');
    const now = this.clock.now();

    const status = nextContractStatus(link.status, event.status);
    if (status !== link.status) {
      await tx.setContractStatus(event.contractId, status, now);
    }
    await this.refreshStatus(tx, conversation, now);
    if (event.systemEvent === null) return [];
    const { push } = await appendMessage(
      tx,
      this.ids,
      conversation,
      {
        ...SYSTEM,
        type: 'SYSTEM',
        systemEvent: event.systemEvent,
        contractId: event.contractId,
      },
      now,
    );
    return [push];
  }

  /** contract.terms_revised: TERMS_CHANGED in the contract's conversation. */
  async termsRevised(
    tx: ConversationTx,
    event: TermsRevised,
  ): Promise<MessagePush[]> {
    return this.contractLifecycle(tx, {
      contractId: event.contractId,
      status: 'OFFERED',
      systemEvent: 'TERMS_CHANGED',
    });
  }

  /** rfq.updated: RFQ_UPDATED, with the new version, in every conversation of the RFQ. */
  async rfqUpdated(
    tx: ConversationTx,
    event: RfqUpdated,
  ): Promise<MessagePush[]> {
    const now = this.clock.now();
    await tx.rememberRfq(
      {
        rfqId: event.rfqId,
        buyerOrganizationId: event.buyerOrganizationId,
        status: 'OPEN',
        latestVersion: event.rfqVersion,
      },
      now,
    );
    const pushes: MessagePush[] = [];
    for (const conversation of await tx.conversationsOfRfq(event.rfqId, true)) {
      const { push } = await appendMessage(
        tx,
        this.ids,
        conversation,
        {
          ...SYSTEM,
          type: 'SYSTEM',
          systemEvent: 'RFQ_UPDATED',
          rfqVersion: event.rfqVersion,
        },
        now,
      );
      pushes.push(push);
    }
    return pushes;
  }

  /** rfq.closed: no message (the contract has none for it), only the READ_ONLY rule again. */
  async rfqClosed(
    tx: ConversationTx,
    event: RfqClosed,
  ): Promise<MessagePush[]> {
    const now = this.clock.now();
    const known = await tx.findRfq(event.rfqId);
    await tx.rememberRfq(
      {
        rfqId: event.rfqId,
        buyerOrganizationId: event.buyerOrganizationId,
        status: 'CLOSED',
        latestVersion: known?.latestVersion ?? 1,
      },
      now,
    );
    for (const conversation of await tx.conversationsOfRfq(event.rfqId, true)) {
      await this.refreshStatus(tx, conversation, now);
    }
    return [];
  }

  private async refreshStatus(
    tx: ConversationTx,
    conversation: Conversation,
    now: Date,
  ): Promise<void> {
    const contracts = await tx.contractsOf(conversation.conversationId);
    const rfq =
      conversation.rfqId === null ? null : await tx.findRfq(conversation.rfqId);
    const status = conversationStatus(
      contracts.map((c) => c.status),
      rfq?.status ?? null,
      conversation.rfqId !== null,
    );
    if (status !== conversation.status) {
      conversation.status = status;
      await tx.updateConversation(conversation.conversationId, { status }, now);
    }
  }
}
