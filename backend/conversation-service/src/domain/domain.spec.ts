import {
  conversationStatus,
  nextContractStatus,
  sideOf,
  type Conversation,
} from './conversation';
import {
  GENESIS_HASH,
  contentHash,
  firstBrokenSequence,
  sealMessage,
  type Message,
  type MessageContent,
} from './message';

const content = (sequence: number, text: string): MessageContent => ({
  messageId: `00000000-0000-4000-8000-00000000000${sequence}`,
  conversationId: '77777777-7777-4777-8777-777777777777',
  sequence,
  type: 'TEXT',
  senderUserId: 'aaaaaaaa-0000-4000-8000-000000000001',
  senderOrganizationId: '11111111-1111-4111-8111-111111111111',
  text,
  listingId: null,
  systemEvent: null,
  contractId: null,
  rfqVersion: null,
  matchScore: null,
  createdAt: new Date(`2026-12-03T03:00:0${sequence}.000Z`),
});

const chain = (...texts: string[]): Message[] => {
  const messages: Message[] = [];
  let prev = GENESIS_HASH;
  texts.forEach((text, i) => {
    const sealed = sealMessage(content(i + 1, text), prev);
    messages.push(sealed);
    prev = sealed.contentHash;
  });
  return messages;
};

describe('message hash chain (D131)', () => {
  it('is a stable SHA-256 hex of the content and the previous hash', () => {
    const hash = contentHash(content(1, 'Chào anh'), GENESIS_HASH);

    expect(hash).toMatch(/^[0-9a-f]{64}$/);
    expect(contentHash(content(1, 'Chào anh'), GENESIS_HASH)).toBe(hash);
    expect(contentHash(content(1, 'Chào anh.'), GENESIS_HASH)).not.toBe(hash);
    expect(contentHash(content(1, 'Chào anh'), 'f'.repeat(64))).not.toBe(hash);
  });

  it('holds for messages sealed in order', () => {
    expect(firstBrokenSequence(chain('a', 'b', 'c'))).toBeNull();
    expect(firstBrokenSequence([])).toBeNull();
  });

  it('finds a changed message', () => {
    const messages = chain('a', 'b', 'c');
    messages[1] = { ...messages[1], text: 'B' };

    expect(firstBrokenSequence(messages)).toBe(2);
  });

  it('finds a removed message', () => {
    const [first, , third] = chain('a', 'b', 'c');

    expect(firstBrokenSequence([first, third])).toBe(2);
  });

  it('finds a message inserted with a recomputed hash of its own', () => {
    const [first, second] = chain('a', 'b');
    const forged = sealMessage(
      { ...content(2, 'chèn'), sequence: 2 },
      first.contentHash,
    );

    expect(
      firstBrokenSequence([first, forged, { ...second, sequence: 3 }]),
    ).toBe(3);
  });
});

describe('conversationStatus (design §2.1, D151)', () => {
  it.each([
    ['RFQ', null, null, 'OPEN'],
    ['RFQ', 'OPEN', null, 'OPEN'],
    ['RFQ', 'CLOSED', null, 'READ_ONLY'],
    ['CONTRACT', 'CLOSED', 'ACTIVE', 'OPEN'],
    ['CONTRACT', null, 'OFFERED', 'OPEN'],
    ['CONTRACT', null, 'SETTLED', 'READ_ONLY'],
    ['CONTRACT', 'OPEN', 'ACTIVATION_FAILED', 'READ_ONLY'],
    ['CONTRACT', null, 'SUPERSEDED', 'READ_ONLY'],
  ] as const)(
    '%s conversation, RFQ %s, contract %s is %s',
    (kind, rfq, contract, expected) => {
      expect(conversationStatus(kind, rfq, contract)).toBe(expected);
    },
  );
});

describe('nextContractStatus', () => {
  it('never moves back, and a final state stays', () => {
    expect(nextContractStatus('OFFERED', 'SIGNED')).toBe('SIGNED');
    expect(nextContractStatus('ACTIVE', 'SIGNED')).toBe('ACTIVE');
    expect(nextContractStatus('SETTLED', 'TERMINATED')).toBe('SETTLED');
    expect(nextContractStatus('SIGNED', 'ACTIVATION_FAILED')).toBe(
      'ACTIVATION_FAILED',
    );
  });
});

describe('sideOf', () => {
  const c: Conversation = {
    conversationId: 'c',
    buyerOrganizationId: 'buyer',
    sellerOrganizationId: 'seller',
    rfqId: 'r',
    kind: 'RFQ',
    sellerVisible: false,
    status: 'OPEN',
    lastSequence: 0,
    lastMessageAt: null,
    createdAt: new Date(),
  };

  it('hides the conversation from the seller until it is visible (§2.2)', () => {
    expect(sideOf(c, 'buyer')).toBe('BUYER');
    expect(sideOf(c, 'seller')).toBeNull();
    expect(sideOf({ ...c, sellerVisible: true }, 'seller')).toBe('SELLER');
    expect(sideOf(c, 'other')).toBeNull();
  });
});
