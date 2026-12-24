import {
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../test/support/fakes';
import {
  BUYER_ORG,
  CONTRACT_ID,
  RFQ_ID,
  SELLER_ORG,
} from '../../test/support/fixtures';
import { AnchorChainHeads } from './anchor-chain-heads';
import { ConversationEventHandlers } from './event-handlers';

describe('AnchorChainHeads (design §2.4, D151)', () => {
  let store: InMemoryConversationStore;
  let handlers: ConversationEventHandlers;
  let anchor: AnchorChainHeads;
  const clock = new FixedClock();
  /** The CONTRACT conversation the handlers open first. */
  const CONTRACT_CONVERSATION = '00000000-0000-4000-8000-000000000001';

  beforeEach(async () => {
    store = new InMemoryConversationStore();
    handlers = new ConversationEventHandlers(clock, new SequentialIds(), {
      log: jest.fn(),
    });
    anchor = new AnchorChainHeads(store, clock);
    await store.inTransaction((tx) =>
      handlers.contractCreated(tx, {
        contractId: CONTRACT_ID,
        rfqId: RFQ_ID,
        buyerOrganizationId: BUYER_ORG,
        sellerOrganizationId: SELLER_ORG,
      }),
    );
  });

  it('anchors the head of a CONTRACT conversation with new messages, once', async () => {
    expect(await anchor.run()).toBe(1);

    const [head] = store.messagesOf(CONTRACT_CONVERSATION);
    expect(store.state.chainHeads).toEqual([
      {
        conversationId: CONTRACT_CONVERSATION,
        contractId: CONTRACT_ID,
        lastSequence: 1,
        headHash: head.contentHash,
        recordedAt: clock.now(),
      },
    ]);
    expect(await anchor.run()).toBe(0);
    expect(store.state.chainHeads).toHaveLength(1);
  });

  it('anchors again only after a new message, at the new head', async () => {
    await anchor.run();
    await store.inTransaction((tx) =>
      handlers.contractLifecycle(tx, {
        contractId: CONTRACT_ID,
        status: 'SIGNED',
        systemEvent: 'CONTRACT_SIGNED',
        occurredAt: clock.now(),
      }),
    );

    expect(await anchor.run()).toBe(1);
    expect(store.state.chainHeads.at(-1)).toMatchObject({
      lastSequence: 2,
      headHash: store.messagesOf(CONTRACT_CONVERSATION)[1].contentHash,
    });
  });

  it('never anchors an RFQ conversation', async () => {
    store.state.chainHeads = [];
    store.state.anchored.set(CONTRACT_CONVERSATION, 1);
    await store.inTransaction((tx) =>
      handlers.listingIntroduced(tx, {
        introductionId: '99999999-9999-4999-8999-999999999999',
        rfqId: RFQ_ID,
        rfqVersion: 1,
        buyerOrganizationId: BUYER_ORG,
        sellerOrganizationId: SELLER_ORG,
        listingId: '55555555-5555-4555-8555-555555555555',
        score: '80',
      }),
    );

    expect(await anchor.run()).toBe(0);
    expect(store.state.chainHeads).toEqual([]);
  });

  it('records nothing when the outbox write fails: the next run anchors the same head', async () => {
    store.failNextWrite = new Error('db down');

    await expect(anchor.run()).rejects.toThrow('db down');
    expect(store.state.chainHeads).toEqual([]);
    expect(await anchor.run()).toBe(1);
  });
});
