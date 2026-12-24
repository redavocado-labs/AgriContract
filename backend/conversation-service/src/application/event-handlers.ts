import {
  conversationStatus,
  nextContractStatus,
  type ContractStatus,
  type Conversation,
} from '../domain/conversation';
import type { SystemEvent } from '../domain/message';
import { appendMessage } from './append-message';
import type {
  Clock,
  ContractLifecycle,
  ConversationTx,
  IdGenerator,
  MessagePush,
} from './ports';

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
  rfqId: string | null;
  buyerOrganizationId: string | null;
  sellerOrganizationId: string | null;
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
  occurredAt: Date;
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
  // contract.activation_failed says it (contract-service publishes only that one on a failed activation).
  ACTIVATION_FAILURE: { status: 'ACTIVATION_FAILED', systemEvent: null },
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
    private readonly logger: { log(message: string): void },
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
        kind: 'RFQ',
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
      // An introduction that arrives after rfq.closed opens it read-only.
      await this.refreshStatus(tx, conversation, now);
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
   * contract.created (D151): every contract gets its own CONTRACT
   * conversation, whether or not the offer came from an RFQ conversation
   * (conversationId is a reference only, nothing is copied); says OFFER_SENT,
   * then applies the lifecycle events that arrived before it (#985).
   * The parties of the chat are organizations, so a contract sent without
   * them gets none, now or later (#980).
   */
  async contractCreated(
    tx: ConversationTx,
    event: ContractCreated,
  ): Promise<MessagePush[]> {
    if ((await tx.findContract(event.contractId)) !== null) return [];
    if (
      event.buyerOrganizationId === null ||
      event.sellerOrganizationId === null
    ) {
      // Once D132 makes both ids required in contract.created, this is an InconsistentEventError again.
      this.logger.log(
        `CONTRACT_CHAT_SKIPPED_NO_ORGANIZATION contractId=${event.contractId}`,
      );
      return [];
    }
    const now = this.clock.now();
    const conversation: Conversation = {
      conversationId: this.ids.newId(),
      buyerOrganizationId: event.buyerOrganizationId,
      sellerOrganizationId: event.sellerOrganizationId,
      rfqId: event.rfqId,
      kind: 'CONTRACT',
      sellerVisible: true,
      status: 'OPEN',
      lastSequence: 0,
      lastMessageAt: null,
      createdAt: now,
    };
    await tx.insertConversation(conversation);

    await tx.linkContract(
      {
        contractId: event.contractId,
        conversationId: conversation.conversationId,
        status: 'OFFERED',
      },
      now,
    );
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
    const pushes = [push];
    for (const early of await tx.takeParkedContractEvents(event.contractId)) {
      pushes.push(...(await this.contractLifecycle(tx, early)));
    }
    return pushes;
  }

  /**
   * contract.signed / activated / withdrawn / terminated / settled /
   * activation_failed: the system message, if the event has one, and the
   * READ_ONLY rule again. An event of a contract not linked yet is parked:
   * every routing key has its own queue, so it may overtake contract.created.
   */
  async contractLifecycle(
    tx: ConversationTx,
    event: ContractLifecycle,
  ): Promise<MessagePush[]> {
    const link = await tx.findContract(event.contractId, true);
    if (link === null) {
      await tx.parkContractEvent(event, this.clock.now());
      return [];
    }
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
      occurredAt: event.occurredAt,
    });
  }

  /** rfq.updated: RFQ_UPDATED, with the new version, in every RFQ conversation of the RFQ. */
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
    for (const conversation of await rfqConversations(tx, event.rfqId)) {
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

  /** rfq.closed: no message; the RFQ's conversations become READ_ONLY (D151). */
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
    for (const conversation of await rfqConversations(tx, event.rfqId)) {
      await this.refreshStatus(tx, conversation, now);
    }
    return [];
  }

  private async refreshStatus(
    tx: ConversationTx,
    conversation: Conversation,
    now: Date,
  ): Promise<void> {
    const rfq =
      conversation.kind === 'RFQ' && conversation.rfqId !== null
        ? await tx.findRfq(conversation.rfqId)
        : null;
    const [contract] =
      conversation.kind === 'CONTRACT'
        ? await tx.contractsOf(conversation.conversationId)
        : [];
    const status = conversationStatus(
      conversation.kind,
      rfq?.status ?? null,
      contract?.status ?? null,
    );
    if (status !== conversation.status) {
      conversation.status = status;
      await tx.updateConversation(conversation.conversationId, { status }, now);
    }
  }
}

/** The RFQ conversations of an RFQ, locked; CONTRACT conversations only keep the rfqId as a reference. */
async function rfqConversations(
  tx: ConversationTx,
  rfqId: string,
): Promise<Conversation[]> {
  return (await tx.conversationsOfRfq(rfqId, true)).filter(
    (c) => c.kind === 'RFQ',
  );
}
