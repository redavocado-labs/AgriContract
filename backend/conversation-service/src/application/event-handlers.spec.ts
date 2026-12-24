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
  rfqId: RFQ_ID,
  buyerOrganizationId: BUYER_ORG,
  sellerOrganizationId: SELLER_ORG,
  ...overrides,
});

describe('ConversationEventHandlers (design §5)', () => {
  let store: InMemoryConversationStore;
  let handlers: ConversationEventHandlers;
  let log: jest.Mock<void, [string]>;
  const run = <T>(
    work: (
      h: ConversationEventHandlers,
      tx: ReturnType<InMemoryConversationStore['tx']>,
    ) => Promise<T>,
  ) => store.inTransaction((tx) => work(handlers, tx));

  beforeEach(() => {
    store = new InMemoryConversationStore();
    log = jest.fn<void, [string]>();
    handlers = new ConversationEventHandlers(
      new FixedClock(),
      new SequentialIds(),
      { log },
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
        kind: 'RFQ',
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

    it('an introduction that arrives after rfq.closed opens the conversation read-only', async () => {
      await run((h, tx) =>
        h.rfqClosed(tx, { rfqId: RFQ_ID, buyerOrganizationId: BUYER_ORG }),
      );

      await run((h, tx) => h.listingIntroduced(tx, INTRODUCTION));

      const [c] = [...store.state.conversations.values()];
      expect(c.status).toBe('READ_ONLY');
    });

    it('dead-letters an introduction whose buyer is not the conversation buyer', async () => {
      store.add(conversation({ buyerOrganizationId: OTHER_ORG }));

      await expect(
        run((h, tx) => h.listingIntroduced(tx, INTRODUCTION)),
      ).rejects.toBeInstanceOf(InconsistentEventError);
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([]);
    });
  });

  /** The CONTRACT conversation handlers open: the first id SequentialIds gives. */
  const CONTRACT_CONVERSATION = '00000000-0000-4000-8000-000000000001';
  const occurredAt = new FixedClock().now();
  const lifecycle = (
    status: Parameters<
      ConversationEventHandlers['contractLifecycle']
    >[1]['status'],
    systemEvent: Parameters<
      ConversationEventHandlers['contractLifecycle']
    >[1]['systemEvent'],
    contractId = CONTRACT_ID,
  ) =>
    run((h, tx) =>
      h.contractLifecycle(tx, { contractId, status, systemEvent, occurredAt }),
    );
  const statusOf = (id: string) => store.state.conversations.get(id)?.status;

  describe('contract.created (D151)', () => {
    it('opens a CONTRACT conversation of its own, even when the offer came from an RFQ conversation, and says OFFER_SENT', async () => {
      store.add(conversation());

      const pushes = await run((h, tx) => h.contractCreated(tx, created()));

      expect(
        store.state.conversations.get(CONTRACT_CONVERSATION),
      ).toMatchObject({
        kind: 'CONTRACT',
        rfqId: RFQ_ID,
        buyerOrganizationId: BUYER_ORG,
        sellerOrganizationId: SELLER_ORG,
        sellerVisible: true,
        status: 'OPEN',
      });
      expect(store.state.contracts.get(CONTRACT_ID)).toEqual({
        contractId: CONTRACT_ID,
        conversationId: CONTRACT_CONVERSATION,
        status: 'OFFERED',
      });
      expect(store.messagesOf(CONTRACT_CONVERSATION)).toEqual([
        expect.objectContaining({
          type: 'SYSTEM',
          systemEvent: 'OFFER_SENT',
          contractId: CONTRACT_ID,
        }),
      ]);
      // Nothing is written into, or copied from, the RFQ conversation.
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([]);
      expect(pushes).toEqual([
        expect.objectContaining({ audience: [BUYER_ORG, SELLER_ORG] }),
      ]);
    });

    it('gives every contract its own conversation, and a contract already seen is a no-op', async () => {
      await run((h, tx) => h.contractCreated(tx, created()));
      await run((h, tx) =>
        h.contractCreated(
          tx,
          created({ contractId: CONTRACT_ID_2, rfqId: null }),
        ),
      );

      expect(await run((h, tx) => h.contractCreated(tx, created()))).toEqual(
        [],
      );
      expect(store.state.conversations.size).toBe(2);
      expect(store.state.contracts.get(CONTRACT_ID_2)?.conversationId).not.toBe(
        CONTRACT_CONVERSATION,
      );
    });

    it.each([
      [
        'either organization',
        { buyerOrganizationId: null, sellerOrganizationId: null },
      ],
      ['the buyer organization', { buyerOrganizationId: null }],
      ['the seller organization', { sellerOrganizationId: null }],
    ])(
      'opens no chat for a contract without %s (D132 fields not sent yet), logs it, and shows none of its later events',
      async (_case, missing) => {
        expect(
          await run((h, tx) => h.contractCreated(tx, created(missing))),
        ).toEqual([]);
        expect(log.mock.calls).toEqual([
          [`CONTRACT_CHAT_SKIPPED_NO_ORGANIZATION contractId=${CONTRACT_ID}`],
        ]);

        expect(await lifecycle('SIGNED', 'CONTRACT_SIGNED')).toEqual([]);
        expect(store.state.contracts.size).toBe(0);
        expect(store.state.conversations.size).toBe(0);
      },
    );
  });

  describe('lifecycle and READ_ONLY', () => {
    beforeEach(() => run((h, tx) => h.contractCreated(tx, created())));

    it('writes the system message of each event, and READ_ONLY once the contract is final', async () => {
      await lifecycle('SIGNED', 'CONTRACT_SIGNED');
      await lifecycle('ACTIVE', 'CONTRACT_ACTIVATED');
      await run((h, tx) =>
        h.termsRevised(tx, { contractId: CONTRACT_ID, occurredAt }),
      );
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('OPEN');

      await lifecycle('SETTLED', 'CONTRACT_SETTLED');

      expect(
        store.messagesOf(CONTRACT_CONVERSATION).map((m) => m.systemEvent),
      ).toEqual([
        'OFFER_SENT',
        'CONTRACT_SIGNED',
        'CONTRACT_ACTIVATED',
        'TERMS_CHANGED',
        'CONTRACT_SETTLED',
      ]);
      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe('SETTLED');
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('READ_ONLY');
      expect(
        firstBrokenSequence(store.messagesOf(CONTRACT_CONVERSATION)),
      ).toBeNull();
    });

    it('a failed activation says CONTRACT_TERMINATED and closes the chat (contract.activation_failed)', async () => {
      await lifecycle('SIGNED', 'CONTRACT_SIGNED');
      await lifecycle('ACTIVATION_FAILED', 'CONTRACT_TERMINATED');

      expect(store.messagesOf(CONTRACT_CONVERSATION).at(-1)).toMatchObject({
        type: 'SYSTEM',
        systemEvent: 'CONTRACT_TERMINATED',
        contractId: CONTRACT_ID,
      });
      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe(
        'ACTIVATION_FAILED',
      );
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('READ_ONLY');
    });

    it('a late event never moves the contract back', async () => {
      await lifecycle('WITHDRAWN', 'OFFER_WITHDRAWN');
      await lifecycle('SIGNED', 'CONTRACT_SIGNED');

      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe('WITHDRAWN');
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('READ_ONLY');
    });
  });

  describe('lifecycle events before contract.created (#985)', () => {
    it('are parked, then applied in order once the chat opens: the ended contract is READ_ONLY', async () => {
      expect(await lifecycle('SIGNED', 'CONTRACT_SIGNED')).toEqual([]);
      expect(
        await run((h, tx) =>
          h.termsRevised(tx, { contractId: CONTRACT_ID, occurredAt }),
        ),
      ).toEqual([]);
      expect(await lifecycle('WITHDRAWN', 'OFFER_WITHDRAWN')).toEqual([]);
      // contract.terminated of a withdrawal: a state, no message.
      expect(await lifecycle('WITHDRAWN', null)).toEqual([]);
      expect(await lifecycle('ACTIVE', null, CONTRACT_ID_2)).toEqual([]);
      expect(store.state.conversations.size).toBe(0);

      const pushes = await run((h, tx) => h.contractCreated(tx, created()));

      expect(
        store.messagesOf(CONTRACT_CONVERSATION).map((m) => m.systemEvent),
      ).toEqual([
        'OFFER_SENT',
        'CONTRACT_SIGNED',
        'TERMS_CHANGED',
        'OFFER_WITHDRAWN',
      ]);
      expect(pushes.map((p) => p.sequence)).toEqual([1, 2, 3, 4]);
      expect(store.state.contracts.get(CONTRACT_ID)?.status).toBe('WITHDRAWN');
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('READ_ONLY');
      expect(
        firstBrokenSequence(store.messagesOf(CONTRACT_CONVERSATION)),
      ).toBeNull();
      // Another contract's event keeps waiting for its own contract.created.
      expect(store.state.parked.map((e) => e.contractId)).toEqual([
        CONTRACT_ID_2,
      ]);
    });
  });

  describe('rfq.updated and rfq.closed (D151)', () => {
    const OTHER_CONVERSATION = '77777777-7777-4777-8777-000000000002';

    it('say RFQ_UPDATED in the RFQ conversations only; a closed RFQ makes them READ_ONLY, its contract chats stay as they are', async () => {
      store.add(conversation());
      store.add(
        conversation({
          conversationId: OTHER_CONVERSATION,
          sellerOrganizationId: OTHER_ORG,
        }),
      );
      await run((h, tx) => h.contractCreated(tx, created()));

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
      expect(
        store.messagesOf(CONTRACT_CONVERSATION).map((m) => m.systemEvent),
      ).toEqual(['OFFER_SENT']);

      expect(
        await run((h, tx) =>
          h.rfqClosed(tx, { rfqId: RFQ_ID, buyerOrganizationId: BUYER_ORG }),
        ),
      ).toEqual([]);

      expect(statusOf(CONVERSATION_ID)).toBe('READ_ONLY');
      expect(statusOf(OTHER_CONVERSATION)).toBe('READ_ONLY');
      expect(statusOf(CONTRACT_CONVERSATION)).toBe('OPEN');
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
    // contract.activation_failed says it; this one would only repeat it.
    ['ACTIVATION_FAILURE', 'ACTIVATION_FAILED', null],
    ['TERMINATION_FOR_BREACH', 'TERMINATED', 'CONTRACT_TERMINATED'],
    ['MUTUAL_TERMINATION', 'TERMINATED', 'CONTRACT_TERMINATED'],
  ])('contract.terminated %s is %s with %s', (type, status, systemEvent) => {
    expect(termination(type)).toEqual({ status, systemEvent });
  });
});
