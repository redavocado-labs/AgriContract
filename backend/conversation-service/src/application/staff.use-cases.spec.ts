import {
  FakeDisputes,
  FixedClock,
  InMemoryConversationStore,
} from '../../test/support/fakes';
import {
  BUYER_USER,
  CONTRACT_ID,
  CONVERSATION_ID,
  OPERATOR_USER,
  actor,
  conversation,
} from '../../test/support/fixtures';
import { sealMessage, GENESIS_HASH } from '../domain/message';
import { StaffUseCases } from './staff.use-cases';

const ALL = { afterSequence: null, beforeSequence: null, limit: 50 };
const REASON = 'Tranh chấp khối lượng đợt 2, xem trao đổi về cân.';

describe('StaffUseCases (design §2.4)', () => {
  let store: InMemoryConversationStore;
  let disputes: FakeDisputes;
  let staff: StaffUseCases;
  const operator = actor(OPERATOR_USER, 'OPERATOR');

  beforeEach(() => {
    store = new InMemoryConversationStore();
    disputes = new FakeDisputes();
    staff = new StaffUseCases(store, disputes, new FixedClock());
    store.add(conversation({ kind: 'CONTRACT', lastSequence: 1 }));
    store.state.contracts.set(CONTRACT_ID, {
      contractId: CONTRACT_ID,
      conversationId: CONVERSATION_ID,
      status: 'ACTIVE',
    });
    store.state.messages.push({
      ...sealMessage(
        {
          messageId: '00000000-0000-4000-8000-000000000001',
          conversationId: CONVERSATION_ID,
          sequence: 1,
          type: 'TEXT',
          senderUserId: BUYER_USER,
          senderOrganizationId: null,
          text: 'Cân được 980 kg',
          listingId: null,
          systemEvent: null,
          contractId: null,
          rfqVersion: null,
          matchScore: null,
          createdAt: new Date('2026-12-02T00:00:00Z'),
        },
        GENESIS_HASH,
      ),
      idempotencyKey: null,
      requestHash: null,
    });
  });

  it('reads while its contract has an open dispute, and records who, why and which contract first', async () => {
    disputes.open.add(CONTRACT_ID);

    const messages = await staff.readForDispute(
      actor(OPERATOR_USER, 'OPERATOR', 'ARBITRATOR', 'BUYER'),
      CONVERSATION_ID,
      `  ${REASON} `,
      ALL,
    );

    expect(messages.map((m) => m.text)).toEqual(['Cân được 980 kg']);
    expect(disputes.asked).toEqual([CONTRACT_ID]);
    expect(store.state.audits).toEqual([
      {
        conversationId: CONVERSATION_ID,
        staffUserId: OPERATOR_USER,
        staffRoles: ['OPERATOR', 'ARBITRATOR'],
        reason: REASON,
        openDisputeContractIds: [CONTRACT_ID],
        range: ALL,
        readAt: new Date('2026-12-03T03:00:00.000Z'),
      },
    ]);
  });

  it('refuses without an open dispute (409), and records nothing', async () => {
    await expect(
      staff.readForDispute(operator, CONVERSATION_ID, REASON, ALL),
    ).rejects.toMatchObject({ status: 409, code: 'NO_OPEN_DISPUTE' });
    expect(store.state.audits).toEqual([]);
  });

  it('is fail-closed: contract-service not answering means no read (503)', async () => {
    disputes.unavailable = true;

    await expect(
      staff.readForDispute(operator, CONVERSATION_ID, REASON, ALL),
    ).rejects.toMatchObject({ status: 503 });
    expect(store.state.audits).toEqual([]);
  });

  it('returns nothing when the read-audit cannot be written', async () => {
    disputes.open.add(CONTRACT_ID);
    store.failNextWrite = new Error('disk full');

    await expect(
      staff.readForDispute(operator, CONVERSATION_ID, REASON, ALL),
    ).rejects.toThrow('disk full');
  });

  it.each([
    ['a short reason', 'quá ngắn', 400],
    ['a blank reason padded to length', ' '.repeat(20), 400],
    ['a 501-character reason', 'x'.repeat(501), 400],
  ])('refuses %s', async (_case, reason, status) => {
    disputes.open.add(CONTRACT_ID);

    await expect(
      staff.readForDispute(operator, CONVERSATION_ID, reason, ALL),
    ).rejects.toMatchObject({ status });
  });

  it('never reads an RFQ conversation (409, D151), even with a contract of its RFQ in dispute; an unknown one is 404', async () => {
    disputes.open.add(CONTRACT_ID);
    store.add(conversation({ kind: 'RFQ', lastSequence: 1 }));
    store.state.contracts.clear();

    await expect(
      staff.readForDispute(operator, CONVERSATION_ID, REASON, ALL),
    ).rejects.toMatchObject({ status: 409, code: 'NO_OPEN_DISPUTE' });
    expect(disputes.asked).toEqual([]);
    await expect(
      staff.readForDispute(
        operator,
        '77777777-7777-4777-8777-000000000000',
        REASON,
        ALL,
      ),
    ).rejects.toMatchObject({ status: 404 });
  });

  it('is for OPERATOR and ARBITRATOR only', async () => {
    disputes.open.add(CONTRACT_ID);

    await expect(
      staff.readForDispute(
        actor(BUYER_USER, 'BUYER'),
        CONVERSATION_ID,
        REASON,
        ALL,
      ),
    ).rejects.toMatchObject({ status: 403 });
    await expect(
      staff.conversationsOfContract(actor(BUYER_USER, 'ADMIN'), CONTRACT_ID),
    ).rejects.toMatchObject({ status: 403 });
  });

  it('finds the conversation of a contract as metadata only, without a dispute or an audit', async () => {
    const found = await staff.conversationsOfContract(
      actor(OPERATOR_USER, 'ARBITRATOR'),
      CONTRACT_ID,
    );

    expect(found).toEqual([
      expect.objectContaining({
        conversationId: CONVERSATION_ID,
        kind: 'CONTRACT',
        contractId: CONTRACT_ID,
        lastMessagePreview: null,
        unread: 0,
      }),
    ]);
    expect(JSON.stringify(found)).not.toContain('980 kg');
    expect(disputes.asked).toEqual([]);
    expect(store.state.audits).toEqual([]);
  });
});
