import {
  FakeListingOwners,
  FakeMemberships,
  FakePush,
  FakeRfqSummaries,
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../test/support/fakes';
import {
  BUYER_ORG,
  BUYER_USER,
  BUYER_VIEWER,
  CONVERSATION_ID,
  IDEMPOTENCY_KEY,
  LISTING_ID,
  OTHER_ORG,
  OTHER_USER,
  RFQ_ID,
  SELLER_ORG,
  SELLER_USER,
  actor,
  conversation,
  membership,
} from '../../test/support/fixtures';
import { firstBrokenSequence } from '../domain/message';
import {
  ConversationUseCases,
  parseSendMessageRequest,
} from './conversation.use-cases';
import type { MessageRange } from './ports';

const ALL: MessageRange = {
  afterSequence: null,
  beforeSequence: null,
  limit: 50,
};
const KEY_2 = '88888888-8888-4888-8888-000000000002';

describe('ConversationUseCases', () => {
  let store: InMemoryConversationStore;
  let members: FakeMemberships;
  let push: FakePush;
  let summaries: FakeRfqSummaries;
  let listings: FakeListingOwners;
  let useCases: ConversationUseCases;

  const buyer = actor(BUYER_USER, 'BUYER');
  const seller = actor(SELLER_USER, 'SELLER');
  const text = (t: string) => ({ type: 'TEXT' as const, text: t });

  beforeEach(() => {
    store = new InMemoryConversationStore();
    members = new FakeMemberships();
    push = new FakePush();
    summaries = new FakeRfqSummaries();
    listings = new FakeListingOwners();
    useCases = new ConversationUseCases(
      store,
      members,
      summaries,
      listings,
      push,
      new FixedClock(),
      new SequentialIds(),
    );
    members.add(membership(BUYER_USER, BUYER_ORG));
    members.add(membership(BUYER_VIEWER, BUYER_ORG, { permissions: [] }));
    members.add(membership(SELLER_USER, SELLER_ORG));
    members.add(membership(OTHER_USER, OTHER_ORG));
  });

  describe('send', () => {
    it('stores the message with sequence and chained hash, then pushes ids only to both organizations', async () => {
      store.add(conversation());

      const first = await useCases.send(
        buyer,
        CONVERSATION_ID,
        IDEMPOTENCY_KEY,
        text('Chào anh'),
      );
      const second = await useCases.send(
        seller,
        CONVERSATION_ID,
        KEY_2,
        text('Chào chị'),
      );

      expect(first.message).toMatchObject({
        sequence: 1,
        type: 'TEXT',
        text: 'Chào anh',
        senderUserId: BUYER_USER,
        senderOrganizationId: BUYER_ORG,
      });
      expect(second.message.sequence).toBe(2);
      expect(firstBrokenSequence(store.messagesOf(CONVERSATION_ID))).toBeNull();
      expect(push.pushed).toEqual([
        {
          conversationId: CONVERSATION_ID,
          messageId: first.message.messageId,
          sequence: 1,
          audience: [BUYER_ORG, SELLER_ORG],
        },
        expect.objectContaining({ sequence: 2 }),
      ]);
    });

    it('replays the same Idempotency-Key and body without a second message or push', async () => {
      store.add(conversation());

      const first = await useCases.send(
        buyer,
        CONVERSATION_ID,
        IDEMPOTENCY_KEY,
        text('Một lần'),
      );
      const again = await useCases.send(
        buyer,
        CONVERSATION_ID,
        IDEMPOTENCY_KEY,
        text('Một lần'),
      );

      expect(again).toEqual({ replayed: true, message: first.message });
      expect(store.messagesOf(CONVERSATION_ID)).toHaveLength(1);
      expect(push.pushed).toHaveLength(1);
    });

    it('refuses the same Idempotency-Key with another body (409)', async () => {
      store.add(conversation());
      await useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('Một'));

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('Hai')),
      ).rejects.toMatchObject({ status: 409, code: 'IDEMPOTENCY_KEY_REUSED' });
    });

    it('refuses a READ_ONLY conversation (409) and stores nothing', async () => {
      store.add(conversation({ status: 'READ_ONLY' }));

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('x')),
      ).rejects.toMatchObject({ status: 409, code: 'CONVERSATION_READ_ONLY' });
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([]);
      expect(push.pushed).toEqual([]);
    });

    it('needs the TRADE permission, asked fresh from user-service (D132)', async () => {
      store.add(conversation());

      await expect(
        useCases.send(
          actor(BUYER_VIEWER, 'BUYER'),
          CONVERSATION_ID,
          IDEMPOTENCY_KEY,
          text('x'),
        ),
      ).rejects.toMatchObject({
        status: 403,
        code: 'TRADE_PERMISSION_REQUIRED',
      });
      expect(members.calls).toEqual([{ userId: BUYER_VIEWER, fresh: true }]);
    });

    it.each([
      ['a removed member', null, 'NOT_ORGANIZATION_MEMBER'],
      ['a suspended member', { suspended: true }, 'MEMBER_SUSPENDED'],
      [
        'an organization not verified',
        { organizationStatus: 'SUSPENDED' as const },
        'ORGANIZATION_NOT_VERIFIED',
      ],
      [
        'a locked organization',
        { lockedUntil: new Date('2026-12-04T00:00:00Z') },
        'ORGANIZATION_LOCKED',
      ],
    ])('refuses %s (403)', async (_case, overrides, code) => {
      store.add(conversation());
      if (overrides === null) members.members.delete(BUYER_USER);
      else members.add(membership(BUYER_USER, BUYER_ORG, overrides));

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('x')),
      ).rejects.toMatchObject({ status: 403, code });
    });

    it('answers 503 when user-service does not answer, and stores nothing', async () => {
      store.add(conversation());
      members.unavailable = true;

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('x')),
      ).rejects.toMatchObject({ status: 503 });
      expect(store.messagesOf(CONVERSATION_ID)).toEqual([]);
    });

    it('hides a conversation from a third organization (404)', async () => {
      store.add(conversation());

      await expect(
        useCases.send(
          actor(OTHER_USER, 'BUYER'),
          CONVERSATION_ID,
          IDEMPOTENCY_KEY,
          text('x'),
        ),
      ).rejects.toMatchObject({ status: 404, code: 'CONVERSATION_NOT_FOUND' });
    });

    it('lets the seller attach only a listing of its own organization', async () => {
      store.add(conversation());
      const card = { type: 'LISTING_CARD' as const, listingId: LISTING_ID };

      listings.unavailable = true;
      await expect(
        useCases.send(seller, CONVERSATION_ID, IDEMPOTENCY_KEY, card),
      ).rejects.toMatchObject({ status: 503, code: 'DEPENDENCY_UNAVAILABLE' });

      listings.unavailable = false;
      await expect(
        useCases.send(seller, CONVERSATION_ID, IDEMPOTENCY_KEY, card),
      ).rejects.toMatchObject({ status: 403, code: 'LISTING_NOT_OWNED' });

      listings.sellers.set(LISTING_ID, OTHER_ORG);
      await expect(
        useCases.send(seller, CONVERSATION_ID, IDEMPOTENCY_KEY, card),
      ).rejects.toMatchObject({ status: 403, code: 'LISTING_NOT_OWNED' });

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, card),
      ).rejects.toMatchObject({ status: 403, code: 'LISTING_NOT_OWNED' });

      listings.sellers.set(LISTING_ID, SELLER_ORG);
      const sent = await useCases.send(
        seller,
        CONVERSATION_ID,
        IDEMPOTENCY_KEY,
        card,
      );
      expect(sent.message).toMatchObject({
        type: 'LISTING_CARD',
        listingId: LISTING_ID,
        text: null,
      });
    });

    it('a message that cannot be stored is not pushed', async () => {
      store.add(conversation());
      store.failNextWrite = new Error('deadlock');

      await expect(
        useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('x')),
      ).rejects.toThrow('deadlock');
      expect(push.pushed).toEqual([]);
    });
  });

  describe('automatic introduction (§2.2)', () => {
    beforeEach(() => {
      store.add(conversation({ sellerVisible: false }));
    });

    it('is hidden from the seller until the buyer replies', async () => {
      await expect(useCases.get(seller, CONVERSATION_ID)).rejects.toMatchObject(
        { status: 404 },
      );
      await expect(
        useCases.messages(seller, CONVERSATION_ID, ALL),
      ).rejects.toMatchObject({ status: 404 });
      await expect(
        useCases.send(seller, CONVERSATION_ID, IDEMPOTENCY_KEY, text('x')),
      ).rejects.toMatchObject({ status: 404 });
      expect(
        (await useCases.list(seller, { rfqId: null, contractId: null }, 0, 20))
          .content,
      ).toEqual([]);
    });

    it('the buyer first message makes it visible and is pushed to the seller too', async () => {
      await useCases.send(
        buyer,
        CONVERSATION_ID,
        IDEMPOTENCY_KEY,
        text('Tôi quan tâm'),
      );

      expect((await useCases.get(seller, CONVERSATION_ID)).sellerVisible).toBe(
        true,
      );
      expect(push.pushed[0].audience).toEqual([BUYER_ORG, SELLER_ORG]);
      expect(
        await useCases.messages(seller, CONVERSATION_ID, ALL),
      ).toHaveLength(1);
    });
  });

  describe('openRfqConversation', () => {
    const rfq = (status: 'OPEN' | 'CLOSED' = 'OPEN') =>
      summaries.owners.set(RFQ_ID, { buyerOrganizationId: BUYER_ORG, status });

    it('opens one conversation per (rfqId, seller), visible to the seller at once, and returns it again', async () => {
      rfq();
      listings.sellers.set(LISTING_ID, SELLER_ORG);

      const first = await useCases.openRfqConversation(
        buyer,
        RFQ_ID,
        LISTING_ID,
      );
      const again = await useCases.openRfqConversation(
        buyer,
        RFQ_ID,
        LISTING_ID,
      );

      expect(first.created).toBe(true);
      expect(first.conversation).toMatchObject({
        kind: 'RFQ',
        rfqId: RFQ_ID,
        buyerOrganizationId: BUYER_ORG,
        sellerOrganizationId: SELLER_ORG,
        sellerVisible: true,
        status: 'OPEN',
        contractId: null,
        lastMessagePreview: null,
        unread: 0,
        bindingNotice: 'Chỉ điều khoản trong hợp đồng có hiệu lực',
      });
      expect(again).toEqual({
        created: false,
        conversation: first.conversation,
      });
      expect(store.state.conversations.size).toBe(1);
    });

    it('returns the introduced conversation as it is', async () => {
      rfq();
      listings.sellers.set(LISTING_ID, SELLER_ORG);
      store.add(conversation({ sellerVisible: false }));

      const opened = await useCases.openRfqConversation(
        buyer,
        RFQ_ID,
        LISTING_ID,
      );

      expect(opened.created).toBe(false);
      expect(opened.conversation.conversationId).toBe(CONVERSATION_ID);
      expect(opened.conversation.sellerVisible).toBe(false);
    });

    it('asks the owners synchronously (D150): another organization RFQ or an unknown RFQ (403), a closed RFQ (409), an unknown listing (404), no answer (503)', async () => {
      const open = () =>
        useCases.openRfqConversation(buyer, RFQ_ID, LISTING_ID);
      listings.sellers.set(LISTING_ID, SELLER_ORG);

      await expect(open()).rejects.toMatchObject({
        status: 403,
        code: 'NOT_RFQ_OWNER',
      });

      rfq('CLOSED');
      await expect(open()).rejects.toMatchObject({
        status: 409,
        code: 'RFQ_NOT_OPEN',
      });

      await expect(
        useCases.openRfqConversation(
          actor(OTHER_USER, 'BUYER'),
          RFQ_ID,
          LISTING_ID,
        ),
      ).rejects.toMatchObject({ status: 403, code: 'NOT_RFQ_OWNER' });

      await expect(
        useCases.openRfqConversation(seller, RFQ_ID, LISTING_ID),
      ).rejects.toMatchObject({ status: 403, code: 'ROLE_FORBIDDEN' });

      rfq();
      listings.sellers.set(LISTING_ID, BUYER_ORG);
      await expect(open()).rejects.toMatchObject({
        status: 409,
        code: 'OWN_LISTING',
      });

      listings.sellers.clear();
      await expect(open()).rejects.toMatchObject({
        status: 404,
        code: 'LISTING_NOT_FOUND',
      });

      listings.unavailable = true;
      await expect(open()).rejects.toMatchObject({ status: 503 });
      listings.unavailable = false;
      summaries.unavailable = true;
      await expect(open()).rejects.toMatchObject({ status: 503 });
      expect(store.state.conversations.size).toBe(0);
    });

    it('refuses an RFQ whose rfq.closed was already seen, even if rfq-service still says OPEN', async () => {
      rfq();
      listings.sellers.set(LISTING_ID, SELLER_ORG);
      store.state.rfqs.set(RFQ_ID, {
        rfqId: RFQ_ID,
        buyerOrganizationId: BUYER_ORG,
        status: 'CLOSED',
        latestVersion: 1,
      });

      await expect(
        useCases.openRfqConversation(buyer, RFQ_ID, LISTING_ID),
      ).rejects.toMatchObject({ status: 409, code: 'RFQ_NOT_OPEN' });
    });
  });

  describe('reading', () => {
    it('lists messages after or before a sequence, always ascending', async () => {
      store.add(conversation());
      for (let i = 1; i <= 5; i++) {
        await useCases.send(
          buyer,
          CONVERSATION_ID,
          `88888888-8888-4888-8888-00000000000${i}`,
          text(`m${i}`),
        );
      }
      const seqs = async (range: Partial<typeof ALL>) =>
        (
          await useCases.messages(buyer, CONVERSATION_ID, { ...ALL, ...range })
        ).map((m) => m.sequence);

      expect(await seqs({})).toEqual([1, 2, 3, 4, 5]);
      expect(await seqs({ limit: 2 })).toEqual([4, 5]);
      expect(await seqs({ afterSequence: 3 })).toEqual([4, 5]);
      expect(await seqs({ beforeSequence: 4, limit: 2 })).toEqual([2, 3]);
      await expect(
        seqs({ afterSequence: 1, beforeSequence: 3 }),
      ).rejects.toMatchObject({ status: 400 });
    });

    it('lets a member without TRADE read, from the short cache', async () => {
      store.add(conversation());

      await useCases.messages(
        actor(BUYER_VIEWER, 'BUYER'),
        CONVERSATION_ID,
        ALL,
      );

      expect(members.calls).toEqual([{ userId: BUYER_VIEWER, fresh: false }]);
    });

    it('counts unread messages sent by others, and the marker only moves forward', async () => {
      store.add(conversation());
      await useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text('a'));
      await useCases.send(seller, CONVERSATION_ID, KEY_2, text('b'));
      await useCases.send(
        seller,
        CONVERSATION_ID,
        '88888888-8888-4888-8888-000000000003',
        text('c'),
      );

      expect(await useCases.unreadCount(buyer)).toEqual({ unread: 2 });
      expect(await useCases.unreadCount(seller)).toEqual({ unread: 1 });

      await useCases.markRead(buyer, CONVERSATION_ID, 2);
      expect(await useCases.unreadCount(buyer)).toEqual({ unread: 1 });
      await useCases.markRead(buyer, CONVERSATION_ID, 1);
      expect(await useCases.unreadCount(buyer)).toEqual({ unread: 1 });
      await expect(
        useCases.markRead(buyer, CONVERSATION_ID, 4),
      ).rejects.toMatchObject({ status: 400 });
    });

    it('previews the last message: the first 120 characters of a text, the label of anything else', async () => {
      store.add(conversation());
      const long = 'Cà phê '.repeat(30);
      await useCases.send(buyer, CONVERSATION_ID, IDEMPOTENCY_KEY, text(long));

      const [listed] = (
        await useCases.list(buyer, { rfqId: null, contractId: null }, 0, 20)
      ).content;
      expect(listed.lastMessagePreview).toBe([...long].slice(0, 120).join(''));

      listings.sellers.set(LISTING_ID, SELLER_ORG);
      await useCases.send(seller, CONVERSATION_ID, KEY_2, {
        type: 'LISTING_CARD',
        listingId: LISTING_ID,
      });
      expect(
        (await useCases.get(buyer, CONVERSATION_ID)).lastMessagePreview,
      ).toBe('Thẻ nguồn hàng đính kèm');
    });

    it('get shows the latest RFQ summary and whether the RFQ changed since the last read', async () => {
      store.add(conversation());
      summaries.summaries.set(RFQ_ID, { rfqId: RFQ_ID, version: 3 });

      const view = await useCases.get(buyer, CONVERSATION_ID);

      expect(view.rfqSummary).toEqual({ rfqId: RFQ_ID, version: 3 });
      expect(view.rfqUpdatedSinceLastRead).toBe(false);
    });

    it('needs the BUYER or SELLER role', async () => {
      await expect(
        useCases.unreadCount(actor(BUYER_USER, 'OPERATOR')),
      ).rejects.toMatchObject({ status: 403, code: 'ROLE_FORBIDDEN' });
    });
  });
});

describe('parseSendMessageRequest', () => {
  it.each([
    [
      { type: 'TEXT', text: 'ok' },
      { type: 'TEXT', text: 'ok' },
    ],
    [
      { type: 'TEXT', text: 'ạ'.repeat(4000) },
      { type: 'TEXT', text: 'ạ'.repeat(4000) },
    ],
    [
      { type: 'LISTING_CARD', listingId: LISTING_ID.toUpperCase() },
      { type: 'LISTING_CARD', listingId: LISTING_ID },
    ],
  ])('accepts %j', (body, parsed) => {
    expect(parseSendMessageRequest(body)).toEqual(parsed);
  });

  it.each([
    ['not an object', 'hi'],
    ['no type', { text: 'x' }],
    ['a SYSTEM message', { type: 'SYSTEM', text: 'x' }],
    ['an empty text', { type: 'TEXT', text: '' }],
    ['a 4001-character text', { type: 'TEXT', text: 'a'.repeat(4001) }],
    [
      'a text with a listing',
      { type: 'TEXT', text: 'x', listingId: LISTING_ID },
    ],
    ['a card without a UUID', { type: 'LISTING_CARD', listingId: 'l-1' }],
  ])('refuses %s (400)', (_case, body) => {
    expect(() => parseSendMessageRequest(body)).toThrow(
      expect.objectContaining({ status: 400 }) as Error,
    );
  });
});
