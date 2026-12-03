import {
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../test/support/fakes';
import {
  BUYER_ORG,
  CONTRACT_ID,
  CONTRACT_ID_2,
  CONVERSATION_ID,
  LISTING_ID,
  OTHER_ORG,
  RFQ_ID,
  SELLER_ORG,
  conversation,
} from '../../test/support/fixtures';
import { firstBrokenSequence } from '../domain/message';
import {
  ConversationEventHandlers,
  InconsistentEventError,
  termination,
  type ContractCreated,
} from './event-handlers';

const INTRODUCTION = {
  introductionId: '99999999-9999-4999-8999-999999999999',
  rfqId: RFQ_ID,
  rfqVersion: 2,
  buyerOrganizationId: BUYER_ORG,
  sellerOrganizationId: SELLER_ORG,
  listingId: LISTING_ID,
  score: '82.456',
};

const created = (
  overrides: Partial<ContractCreated> = {},
): ContractCreated => ({
  contractId: CONTRACT_ID,
  listingId: LISTING_ID,
  rfqId: RFQ_ID,
  conversationId: CONVERSATION_ID,
  buyerOrganizationId: BUYER_ORG,
  sellerOrganizationId: SELLER_ORG,
  ...overrides,
});

describe('ConversationEventHandlers (design §5)', () => {
  let store: InMemoryConversationStore;
  let handlers: ConversationEventHandlers;
  const run = <T>(
    work: (
      h: ConversationEventHandlers,
      tx: ReturnType<InMemoryConversationStore['tx']>,
    ) => Promise<T>,
  ) => store.inTransaction((tx) => work(handlers, tx));

  beforeEach(() => {
    store = new InMemoryConversationStore();
    handlers = new ConversationEventHandlers(
      new FixedClock(),
      new SequentialIds(),
    );
  });

  describe('rfq.listing_introduced', () => {
    it('opens the conversation hidden from the seller, with the introduction pushed to the buyer only', async () => {
      const pushes = await run((h, tx) =>
        h.listingIntroduced(tx, INTRODUCTION),
      );

      const [c] = [...store.state.conversations.values()];
      expect(c).toMatchObject({
        rfqId: RFQ_ID,
        origin: 'RFQ',
        sellerVisible: false,
        buyerOrganizationId: BUYER_ORG,
        sellerOrganizationId: SELLER_ORG,
        lastSequence: 1,
      });
      expect(store.messagesOf(c.conversationId)).toEqual([
        expect.objectContaining({
          type: 'AUTO_INTRODUCTION',
          listingId: LISTING_ID,
          rfqVersion: 2,
          matchScore: '82.456',
          senderUserId: null,
        }),
      ]);
      expect(pushes).toEqual([
        expect.objectContaining({ audience: [BUYER_ORG], sequence: 1 }),
      ]);
      expect(store.state.rfqs.get(RFQ_ID)).toMatchObject({
        buyerOrganizationId: BUYER_ORG,
        status: 'OPEN',
        latestVersion: 2,
      });
      expect(store.state.listings.get(LISTING_ID)).toBe(SELLER_ORG);
    });

    it('reuses the conversation the buyer already opened (UNIQUE rfqId + seller)', async () => {
      store.add(conversation());

      await run((h, tx) => h.listingIntroduced(tx, INTRODUCTION));

      expect(store.state.conversations.size).toBe(1);
      expect(store.messagesOf(CONVERSATION_ID)).toHaveLength(1);
      expect(
        store.state.conversations.get(CONVERSATION_ID)?.sellerVisible,
      ).toBe(true);
    });

    it('dead-letters an introduction whose buyer is not the conversation buyer', async () => {
      store.add(conversation({ buyerOrganizationId: OTHER_ORG }));

      await expect(
        run((h, tx) => h.listingIntroduced(tx, INTRODUCTION)),
      ).rejects.toBeInstanceOf(InconsistentEventError);
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([]);
    });
  });

  describe('contract.created', () => {
    it('links the contract to the conversation it was offered from and says OFFER_SENT', async () => {
      store.add(conversation());

      const pushes = await run((h, tx) => h.contractCreated(tx, created()));

      expect(store.state.contracts.get(CONTRACT_ID)).toEqual({
        contractId: CONTRACT_ID,
        conversationId: CONVERSATION_ID,
        status: 'OFFERED',
      });
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([
        expect.objectContaining({
          type: 'SYSTEM',
          systemEvent: 'OFFER_SENT',
          contractId: CONTRACT_ID,
        }),
      ]);
      expect(pushes).toHaveLength(1);
    });

    it('opens a DIRECT_OFFER conversation when no conversation is named', async () => {
      await run((h, tx) =>
        h.contractCreated(tx, created({ conversationId: null, rfqId: null })),
      );

      const [c] = [...store.state.conversations.values()];
      expect(c).toMatchObject({
        origin: 'DIRECT_OFFER',
        rfqId: null,
        sellerVisible: true,
        status: 'OPEN',
      });
      expect(store.state.contracts.get(CONTRACT_ID)?.conversationId).toBe(
        c.conversationId,
      );
    });

    it('a contract already linked is a no-op', async () => {
      store.add(conversation());
      await run((h, tx) => h.contractCreated(tx, created()));

      expect(await run((h, tx) => h.contractCreated(tx, created()))).toEqual(
        [],
      );
      expect(store.messagesOf(CONVERSATION_ID)).toHaveLength(1);
    });

    it.each([
      ['an unknown conversation', created()],
      [
        'parties that are not the conversation parties',
        created({ sellerOrganizationId: OTHER_ORG }),
      ],
      [
        'a direct offer without the organizations (D132 fields not sent yet)',
        created({ conversationId: null, buyerOrganizationId: null }),
      ],
    ])('dead-letters %s', async (name, event) => {
      if (!name.startsWith('an unknown')) store.add(conversation());

      await expect(
        run((h, tx) => h.contractCreated(tx, event)),
      ).rejects.toBeInstanceOf(InconsistentEventError);
      expect(store.state.contracts.size).toBe(0);
    });
  });

  describe('lifecycle and READ_ONLY', () => {
    beforeEach(async () => {
      store.add(conversation({ rfqId: null, origin: 'DIRECT_OFFER' }));
      await run((h, tx) => h.contractCreated(tx, created({ rfqId: null })));
    });

    it('writes the system message of each event, and READ_ONLY once every contract is final', async () => {
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'SIGNED',
          systemEvent: 'CONTRACT_SIGNED',
        }),
      );
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'ACTIVE',
          systemEvent: 'CONTRACT_ACTIVATED',
        }),
      );
      await run((h, tx) => h.termsRevised(tx, { contractId: CONTRACT_ID }));
      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'OPEN',
      );

      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'SETTLED',
          systemEvent: 'CONTRACT_SETTLED',
        }),
      );

      expect(
        store.messagesOf(CONVERSATION_ID).map((m) => m.systemEvent),
      ).toEqual([
        'OFFER_SENT',
        'CONTRACT_SIGNED',
        'CONTRACT_ACTIVATED',
        'TERMS_CHANGED',
        'CONTRACT_SETTLED',
      ]);
      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe('SETTLED');
      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'READ_ONLY',
      );
      expect(firstBrokenSequence(store.messagesOf(CONVERSATION_ID))).toBeNull();
    });

    it('a late event never moves the contract back', async () => {
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'WITHDRAWN',
          systemEvent: 'OFFER_WITHDRAWN',
        }),
      );
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'SIGNED',
          systemEvent: 'CONTRACT_SIGNED',
        }),
      );

      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe('WITHDRAWN');
      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'READ_ONLY',
      );
    });

    it('a new offer from a READ_ONLY conversation opens it again', async () => {
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'SETTLED',
          systemEvent: 'CONTRACT_SETTLED',
        }),
      );
      await run((h, tx) =>
        h.contractCreated(
          tx,
          created({ contractId: CONTRACT_ID_2, rfqId: null }),
        ),
      );

      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'OPEN',
      );
    });

    it('ignores a contract this service never linked', async () => {
      expect(
        await run((h, tx) =>
          h.contractLifecycle(tx, {
            contractId: CONTRACT_ID_2,
            status: 'SIGNED',
            systemEvent: 'CONTRACT_SIGNED',
          }),
        ),
      ).toEqual([]);
    });
  });

  describe('rfq.updated and rfq.closed', () => {
    it('says RFQ_UPDATED in every conversation of the RFQ; a closed RFQ makes final ones READ_ONLY', async () => {
      store.add(conversation());
      store.add(
        conversation({
          conversationId: '77777777-7777-4777-8777-000000000002',
          sellerOrganizationId: OTHER_ORG,
        }),
      );
      await run((h, tx) => h.contractCreated(tx, created()));
      await run((h, tx) =>
        h.contractLifecycle(tx, {
          contractId: CONTRACT_ID,
          status: 'SETTLED',
          systemEvent: 'CONTRACT_SETTLED',
        }),
      );
      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'OPEN',
      );

      const pushes = await run((h, tx) =>
        h.rfqUpdated(tx, {
          rfqId: RFQ_ID,
          rfqVersion: 3,
          buyerOrganizationId: BUYER_ORG,
        }),
      );
      expect(pushes).toHaveLength(2);
      expect(store.messagesOf(CONVERSATION_ID).at(-1)).toMatchObject({
        systemEvent: 'RFQ_UPDATED',
        rfqVersion: 3,
      });

      await run((h, tx) =>
        h.rfqClosed(tx, { rfqId: RFQ_ID, buyerOrganizationId: BUYER_ORG }),
      );

      expect(store.state.conversations.get(CONVERSATION_ID)?.status).toBe(
        'READ_ONLY',
      );
      // No contract at all: stays open after the RFQ closes (closeRfq).
      expect(
        store.state.conversations.get('77777777-7777-4777-8777-000000000002')
          ?.status,
      ).toBe('OPEN');
      expect(store.state.rfqs.get(RFQ_ID)).toMatchObject({
        status: 'CLOSED',
        latestVersion: 3,
      });

      await run((h, tx) =>
        h.rfqUpdated(tx, {
          rfqId: RFQ_ID,
          rfqVersion: 2,
          buyerOrganizationId: BUYER_ORG,
        }),
      );
      expect(store.state.rfqs.get(RFQ_ID)).toMatchObject({
        status: 'CLOSED',
        latestVersion: 3,
      });
    });
  });

  it.each([
    ['WITHDRAW_OFFER', 'WITHDRAWN', null],
    ['MUTUAL_REPLACEMENT', 'SUPERSEDED', 'CONTRACT_TERMINATED'],
    ['ACTIVATION_FAILURE', 'ACTIVATION_FAILED', 'CONTRACT_TERMINATED'],
    ['TERMINATION_FOR_BREACH', 'TERMINATED', 'CONTRACT_TERMINATED'],
    ['MUTUAL_TERMINATION', 'TERMINATED', 'CONTRACT_TERMINATED'],
  ])('contract.terminated %s is %s with %s', (type, status, systemEvent) => {
    expect(termination(type)).toEqual({ status, systemEvent });
  });
});
