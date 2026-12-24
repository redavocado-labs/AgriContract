/**
 * Integration test against a real MySQL 8 with the migrations applied
 * (the compose conversation-db after conversation-migrate). Not part of
 * `npm test`; run it with
 *   npm run test:int
 * DB_* environment variables apply, with the usual defaults (localhost:3319).
 */
import { randomUUID } from 'node:crypto';
import { createEnvelope, handleDelivery } from '@agricontract/eventing';
import { createPool, type Pool } from 'mysql2/promise';
import {
  FakeDisputes,
  FakeListingOwners,
  FakeMemberships,
  FakePush,
  FakeRfqSummaries,
  FixedClock,
} from '../../../test/support/fakes';
import { membership } from '../../../test/support/fixtures';
import { AnchorChainHeads } from '../../application/anchor-chain-heads';
import { ConversationUseCases } from '../../application/conversation.use-cases';
import { ConversationEventHandlers } from '../../application/event-handlers';
import type { ContractLifecycle, MessageRange } from '../../application/ports';
import { PurgeParkedEvents } from '../../application/purge-parked-events';
import { StaffUseCases } from '../../application/staff.use-cases';
import { validate } from '../../config/env.validation';
import { firstBrokenSequence } from '../../domain/message';
import type { AmqpService } from '../messaging/amqp.provider';
import { ConversationEventConsumer } from '../messaging/conversation-event.consumer';
import { ParkedEventPurgeJob } from '../messaging/parked-event-purge.job';
import type { RoutingKey } from '../messaging/topology';
import { MysqlConversationStore } from './mysql-conversation.store';

const db = validate({
  ...process.env,
  GATEWAY_INTERNAL_SECRET: 'it',
  SERVICE_INTERNAL_SECRET: 'it',
}).db;
const ALL: MessageRange = {
  afterSequence: null,
  beforeSequence: null,
  limit: 50,
};

describe('MysqlConversationStore on real MySQL', () => {
  let pool: Pool;
  let store: MysqlConversationStore;
  let members: FakeMemberships;
  let push: FakePush;
  let disputes: FakeDisputes;
  let summaries: FakeRfqSummaries;
  let listings: FakeListingOwners;
  let useCases: ConversationUseCases;
  let staff: StaffUseCases;
  let handlers: ConversationEventHandlers;
  const log = jest.fn<void, [string]>();
  const ids = { newId: () => randomUUID() };
  const clock = new FixedClock();

  let buyerOrg: string;
  let sellerOrg: string;
  let buyerUser: string;
  let sellerUser: string;
  let rfqId: string;
  let listingId: string;

  beforeAll(() => {
    pool = createPool({
      host: db.host,
      port: db.port,
      database: db.name,
      user: db.username,
      password: db.password,
      timezone: 'Z',
      connectionLimit: 5,
    });
    store = new MysqlConversationStore(pool);
  });

  afterAll(() => pool.end());

  beforeEach(() => {
    [buyerOrg, sellerOrg, buyerUser, sellerUser, rfqId, listingId] = Array.from(
      { length: 6 },
      () => randomUUID(),
    );
    members = new FakeMemberships();
    members.add(membership(buyerUser, buyerOrg, { tradingRole: 'BUYER' }));
    members.add(membership(sellerUser, sellerOrg, { tradingRole: 'SELLER' }));
    push = new FakePush();
    disputes = new FakeDisputes();
    summaries = new FakeRfqSummaries();
    listings = new FakeListingOwners();
    listings.sellers.set(listingId, sellerOrg);
    useCases = new ConversationUseCases(
      store,
      members,
      summaries,
      listings,
      push,
      clock,
      ids,
    );
    staff = new StaffUseCases(store, disputes, clock);
    handlers = new ConversationEventHandlers(clock, ids, { log });
    clock.current = new Date(clock.current.getTime() + 1_000);
  });

  const buyer = () => ({ userId: buyerUser, roles: ['BUYER'] });
  const seller = () => ({ userId: sellerUser, roles: ['SELLER'] });
  const introduce = () =>
    store.inTransaction((tx) =>
      handlers.listingIntroduced(tx, {
        introductionId: randomUUID(),
        rfqId,
        rfqVersion: 1,
        buyerOrganizationId: buyerOrg,
        sellerOrganizationId: sellerOrg,
        listingId,
        score: '82.456',
      }),
    );
  const theConversation = async () => {
    const page = await useCases.list(
      buyer(),
      { rfqId, contractId: null },
      0,
      20,
    );
    expect(page.totalElements).toBe(1);
    return page.content[0];
  };

  it('runs the chat of design §2–§3: introduction, reply, chain, unread, read marker', async () => {
    await introduce();
    await introduce();
    const c = await theConversation();
    expect(c).toMatchObject({
      sellerVisible: false,
      kind: 'RFQ',
      status: 'OPEN',
      unread: 2,
    });
    await expect(
      useCases.get(seller(), c.conversationId),
    ).rejects.toMatchObject({ status: 404 });

    const key = randomUUID();
    const sent = await useCases.send(buyer(), c.conversationId, key, {
      type: 'TEXT',
      text: 'Chào anh, còn 5 tấn không?',
    });
    const replay = await useCases.send(buyer(), c.conversationId, key, {
      type: 'TEXT',
      text: 'Chào anh, còn 5 tấn không?',
    });
    expect(replay).toEqual({ replayed: true, message: sent.message });
    await expect(
      useCases.send(buyer(), c.conversationId, key, {
        type: 'TEXT',
        text: 'khác',
      }),
    ).rejects.toMatchObject({ code: 'IDEMPOTENCY_KEY_REUSED' });

    await useCases.send(seller(), c.conversationId, randomUUID(), {
      type: 'LISTING_CARD',
      listingId,
    });
    await useCases.send(seller(), c.conversationId, randomUUID(), {
      type: 'TEXT',
      text: 'Còn ạ',
    });

    const messages = await store.read((tx) =>
      tx.messages(c.conversationId, ALL),
    );
    expect(messages.map((m) => [m.sequence, m.type])).toEqual([
      [1, 'AUTO_INTRODUCTION'],
      [2, 'AUTO_INTRODUCTION'],
      [3, 'TEXT'],
      [4, 'LISTING_CARD'],
      [5, 'TEXT'],
    ]);
    expect(firstBrokenSequence(messages)).toBeNull();
    expect(messages[0].createdAt).toEqual(clock.now());

    const seq = async (range: Partial<MessageRange>) =>
      (
        await useCases.messages(seller(), c.conversationId, {
          ...ALL,
          ...range,
        })
      ).map((m) => m.sequence);
    expect(await seq({ afterSequence: 3, limit: 1 })).toEqual([4]);
    expect(await seq({ beforeSequence: 5, limit: 2 })).toEqual([3, 4]);
    expect(await seq({ limit: 2 })).toEqual([4, 5]);

    expect(await useCases.unreadCount(buyer())).toEqual({ unread: 4 });
    expect(await useCases.unreadCount(seller())).toEqual({ unread: 3 });
    await useCases.markRead(buyer(), c.conversationId, 4);
    await useCases.markRead(buyer(), c.conversationId, 2);
    expect(await useCases.unreadCount(buyer())).toEqual({ unread: 1 });
  });

  it('keeps messages insert-only (triggers)', async () => {
    await introduce();
    const c = await theConversation();

    await expect(
      pool.query("UPDATE message SET text = 'sửa' WHERE conversation_id = ?", [
        c.conversationId,
      ]),
    ).rejects.toThrow(/insert-only/);
    await expect(
      pool.query('DELETE FROM message WHERE conversation_id = ?', [
        c.conversationId,
      ]),
    ).rejects.toThrow(/insert-only/);
  });

  it('opens one conversation per (rfqId, seller) under the UNIQUE key', async () => {
    summaries.owners.set(rfqId, {
      buyerOrganizationId: buyerOrg,
      status: 'OPEN',
    });

    const opened = await Promise.all([
      useCases.openRfqConversation(buyer(), rfqId, listingId),
      useCases.openRfqConversation(buyer(), rfqId, listingId),
    ]);

    expect(new Set(opened.map((o) => o.conversation.conversationId)).size).toBe(
      1,
    );
    expect(opened.filter((o) => o.created)).toHaveLength(1);
  });

  it('gives a contract its own CONTRACT conversation next to the RFQ one (rfq_key), each with its own READ_ONLY rule (D151)', async () => {
    const contractId = randomUUID();
    await introduce();
    const rfqChat = await theConversation();
    await store.inTransaction((tx) =>
      handlers.contractCreated(tx, {
        contractId,
        rfqId,
        buyerOrganizationId: buyerOrg,
        sellerOrganizationId: sellerOrg,
      }),
    );
    const [contractChat] = (
      await useCases.list(buyer(), { rfqId: null, contractId }, 0, 20)
    ).content;
    expect(contractChat).toMatchObject({
      kind: 'CONTRACT',
      rfqId,
      contractId,
      sellerVisible: true,
      lastMessagePreview: 'Đã gửi đề nghị hợp đồng mới',
    });
    expect(contractChat.conversationId).not.toBe(rfqChat.conversationId);

    await store.inTransaction((tx) =>
      handlers.rfqUpdated(tx, {
        rfqId,
        rfqVersion: 2,
        buyerOrganizationId: buyerOrg,
      }),
    );
    expect(
      (await useCases.get(buyer(), rfqChat.conversationId))
        .rfqUpdatedSinceLastRead,
    ).toBe(true);
    await useCases.markRead(buyer(), rfqChat.conversationId, 2);
    expect(
      (await useCases.get(buyer(), rfqChat.conversationId))
        .rfqUpdatedSinceLastRead,
    ).toBe(false);

    await store.inTransaction((tx) =>
      handlers.rfqClosed(tx, { rfqId, buyerOrganizationId: buyerOrg }),
    );
    expect((await useCases.get(buyer(), rfqChat.conversationId)).status).toBe(
      'READ_ONLY',
    );
    expect(
      (await useCases.get(buyer(), contractChat.conversationId)).status,
    ).toBe('OPEN');
    expect(await store.read((tx) => tx.findRfq(rfqId))).toMatchObject({
      status: 'CLOSED',
      latestVersion: 2,
    });

    await store.inTransaction((tx) =>
      handlers.contractLifecycle(tx, {
        contractId,
        status: 'ACTIVATION_FAILED',
        systemEvent: 'CONTRACT_TERMINATED',
        occurredAt: clock.now(),
      }),
    );
    const ended = await useCases.get(buyer(), contractChat.conversationId);
    expect(ended).toMatchObject({
      status: 'READ_ONLY',
      lastMessagePreview: 'Hợp đồng đã chấm dứt',
    });
    await expect(
      useCases.send(buyer(), contractChat.conversationId, randomUUID(), {
        type: 'TEXT',
        text: 'x',
      }),
    ).rejects.toMatchObject({ code: 'CONVERSATION_READ_ONLY' });

    const staffFound = await staff.conversationsOfContract(
      { userId: randomUUID(), roles: ['OPERATOR'] },
      contractId,
    );
    expect(staffFound.map((f) => f.conversationId)).toEqual([
      contractChat.conversationId,
    ]);
    expect(staffFound[0].lastMessagePreview).toBeNull();

    disputes.open.add(contractId);
    await expect(
      staff.readForDispute(
        { userId: randomUUID(), roles: ['ARBITRATOR'] },
        rfqChat.conversationId,
        'Tranh chấp chất lượng đợt 1',
        ALL,
      ),
    ).rejects.toMatchObject({ status: 409, code: 'NO_OPEN_DISPUTE' });
    const staffUser = randomUUID();
    const read = await staff.readForDispute(
      { userId: staffUser, roles: ['ARBITRATOR'] },
      contractChat.conversationId,
      'Tranh chấp chất lượng đợt 1',
      ALL,
    );
    expect(read.map((m) => m.systemEvent)).toEqual([
      'OFFER_SENT',
      'CONTRACT_TERMINATED',
    ]);
    const [audits] = await pool.query(
      'SELECT staff_roles, reason, open_dispute_contract_ids FROM staff_read_audit WHERE staff_user_id = ?',
      [staffUser],
    );
    expect(audits).toEqual([
      {
        staff_roles: 'ARBITRATOR',
        reason: 'Tranh chấp chất lượng đợt 1',
        open_dispute_contract_ids: [contractId],
      },
    ]);
  });

  it('acks contract.created without the D132 organization ids: no conversation, nothing dead-lettered (#980)', async () => {
    const contractId = randomUUID();
    const envelope = createEnvelope({
      eventType: 'contract.created',
      producer: 'contract-service',
      aggregateId: contractId,
      // As contract-service sends it today.
      payload: {
        contractId,
        listingId,
        reservedQuantity: '1000.000',
        createdAt: clock.now().toISOString(),
      },
    });
    const consumer = new ConversationEventConsumer(
      {} as AmqpService,
      pool,
      store,
      handlers,
      push,
    );
    const channel = { consume: jest.fn(), ack: jest.fn(), nack: jest.fn() };
    log.mockClear();

    expect(
      await handleDelivery(
        { content: Buffer.from(JSON.stringify(envelope)) },
        {
          channel,
          queue: 'conversation-svc.contract.created',
          consumer: consumer.consumerOf('contract.created'),
        },
      ),
    ).toBe('ACK_PROCESSED');

    expect(channel.ack).toHaveBeenCalledTimes(1);
    expect(channel.nack).not.toHaveBeenCalled();
    expect(log).toHaveBeenCalledWith(
      `CONTRACT_CHAT_SKIPPED_NO_ORGANIZATION contractId=${contractId}`,
    );
    const [[rows]] = (await pool.query(
      `SELECT (SELECT COUNT(*) FROM conversation_contract WHERE contract_id = ?) AS contracts,
              (SELECT COUNT(*) FROM processed_event WHERE event_id = ?) AS processed`,
      [contractId, envelope.eventId],
    )) as unknown as [Array<{ contracts: number; processed: number }>];
    expect(rows).toEqual({ contracts: 0, processed: 1 });
  });

  describe('lifecycle events before contract.created (#985)', () => {
    const contractCreated = (contractId: string) =>
      store.inTransaction((tx) =>
        handlers.contractCreated(tx, {
          contractId,
          rfqId: null,
          buyerOrganizationId: buyerOrg,
          sellerOrganizationId: sellerOrg,
        }),
      );
    const expectEndedChat = async (
      contractId: string,
      systemEvents = ['OFFER_SENT', 'OFFER_WITHDRAWN'],
    ) => {
      const [chat] = (
        await useCases.list(buyer(), { rfqId: null, contractId }, 0, 20)
      ).content;
      expect(chat).toMatchObject({ kind: 'CONTRACT', status: 'READ_ONLY' });
      const messages = await store.read((tx) =>
        tx.messages(chat.conversationId, ALL),
      );
      expect(messages.map((m) => m.systemEvent)).toEqual(systemEvents);
      expect(firstBrokenSequence(messages)).toBeNull();
      const [parked] = (await pool.query(
        'SELECT COUNT(*) AS n FROM parked_contract_event WHERE contract_id = ?',
        [contractId],
      )) as unknown as [Array<{ n: number }>];
      expect(Number(parked[0].n)).toBe(0);
    };

    const deliveryOf = (contractId: string) => {
      const consumer = new ConversationEventConsumer(
        {} as AmqpService,
        pool,
        store,
        handlers,
        push,
      );
      const channel = { consume: jest.fn(), ack: jest.fn(), nack: jest.fn() };
      return (
        eventType: RoutingKey,
        payload: Record<string, unknown>,
        occurredAt = clock.now(),
      ) =>
        handleDelivery(
          {
            content: Buffer.from(
              JSON.stringify(
                createEnvelope({
                  eventType,
                  producer: 'contract-service',
                  aggregateId: contractId,
                  occurredAt,
                  payload: { contractId, ...payload },
                }),
              ),
            ),
          },
          {
            channel,
            queue: `conversation-svc.${eventType}`,
            consumer: consumer.consumerOf(eventType),
          },
        );
    };

    it('consumed first, contract.withdrawn and contract.terminated close the chat as it opens', async () => {
      const contractId = randomUUID();
      const deliver = deliveryOf(contractId);

      expect([
        await deliver('contract.withdrawn', {}),
        await deliver('contract.terminated', {
          terminationType: 'WITHDRAW_OFFER',
        }),
        await deliver('contract.created', {
          buyerOrganizationId: buyerOrg,
          sellerOrganizationId: sellerOrg,
        }),
      ]).toEqual(['ACK_PROCESSED', 'ACK_PROCESSED', 'ACK_PROCESSED']);

      await expectEndedChat(contractId);
      expect(push.pushed.map((p) => p.sequence)).toEqual([1, 2]);
    });

    it('consumed in the reverse of their occurredAt, are written in the order they happened (#1090)', async () => {
      const contractId = randomUUID();
      const deliver = deliveryOf(contractId);
      const minute = (n: number) =>
        new Date(clock.now().getTime() - (10 - n) * 60_000);

      expect([
        await deliver(
          'contract.terminated',
          { terminationType: 'MUTUAL_TERMINATION' },
          minute(4),
        ),
        await deliver('contract.activated', {}, minute(3)),
        await deliver('contract.signed', {}, minute(2)),
        await deliver('contract.terms_revised', {}, minute(1)),
        await deliver(
          'contract.created',
          { buyerOrganizationId: buyerOrg, sellerOrganizationId: sellerOrg },
          minute(0),
        ),
      ]).toEqual(Array(5).fill('ACK_PROCESSED'));

      await expectEndedChat(contractId, [
        'OFFER_SENT',
        'TERMS_CHANGED',
        'CONTRACT_SIGNED',
        'CONTRACT_ACTIVATED',
        'CONTRACT_TERMINATED',
      ]);
    });

    it('sort a row parked before V4 by parked_at, and equal times by id', async () => {
      const contractId = randomUUID();
      const now = clock.now();
      const second = (n: number) => new Date(now.getTime() + n * 1_000);
      const event = (
        status: ContractLifecycle['status'],
        occurredAt: Date,
      ) => ({ contractId, status, systemEvent: null, occurredAt });
      await store.inTransaction(async (tx) => {
        await tx.parkContractEvent(event('SETTLED', second(3)), now);
        await tx.parkContractEvent(event('SIGNED', second(1)), now);
        await tx.parkContractEvent(event('ACTIVE', second(1)), now);
      });
      await pool.query(
        "INSERT INTO parked_contract_event (contract_id, status, parked_at) VALUES (?, 'TERMINATED', ?)",
        [contractId, second(2)],
      );

      expect(
        await store.inTransaction((tx) =>
          tx.takeParkedContractEvents(contractId),
        ),
      ).toEqual([
        event('SIGNED', second(1)),
        event('ACTIVE', second(1)),
        event('TERMINATED', second(2)),
        event('SETTLED', second(3)),
      ]);
    });

    it('are purged after 30 days when the contract never gets a chat', async () => {
      const contractId = randomUUID();
      const day = 24 * 60 * 60 * 1_000;
      const now = clock.now().getTime();
      const signed = {
        contractId,
        status: 'SIGNED',
        systemEvent: 'CONTRACT_SIGNED',
        occurredAt: clock.now(),
      } as const;
      await store.inTransaction(async (tx) => {
        await tx.parkContractEvent(signed, new Date(now - 31 * day));
        await tx.parkContractEvent(
          { ...signed, status: 'WITHDRAWN', systemEvent: 'OFFER_WITHDRAWN' },
          new Date(now - 29 * day),
        );
      });

      await new ParkedEventPurgeJob(new PurgeParkedEvents(store, clock)).run();

      expect(
        await store.inTransaction((tx) =>
          tx.takeParkedContractEvents(contractId),
        ),
      ).toEqual([
        { ...signed, status: 'WITHDRAWN', systemEvent: 'OFFER_WITHDRAWN' },
      ]);
    });

    it('is not lost when contract.created runs between its lookup and its parking', async () => {
      const contractId = randomUUID();
      let lookedUp!: () => void;
      let resume!: () => void;
      const afterLookup = new Promise<void>((resolve) => (lookedUp = resolve));
      const paused = new Promise<void>((resolve) => (resume = resolve));

      const withdrawn = store.inTransaction((tx) => {
        const park = tx.parkContractEvent.bind(tx);
        tx.parkContractEvent = async (event, now) => {
          lookedUp();
          await paused;
          await park(event, now);
        };
        return handlers.contractLifecycle(tx, {
          contractId,
          status: 'WITHDRAWN',
          systemEvent: 'OFFER_WITHDRAWN',
          occurredAt: clock.now(),
        });
      });
      await afterLookup;
      const created = contractCreated(contractId);
      // Long enough for contract.created to commit if nothing made it wait.
      await new Promise((resolve) => setTimeout(resolve, 300));
      resume();
      await Promise.all([withdrawn, created]);

      await expectEndedChat(contractId);
    });
  });

  it('anchors the head of a CONTRACT conversation into event_outbox once, never an RFQ conversation (D151)', async () => {
    const contractId = randomUUID();
    await introduce();
    await store.inTransaction((tx) =>
      handlers.contractCreated(tx, {
        contractId,
        rfqId,
        buyerOrganizationId: buyerOrg,
        sellerOrganizationId: sellerOrg,
      }),
    );
    const [chat] = (
      await useCases.list(buyer(), { rfqId: null, contractId }, 0, 20)
    ).content;
    const anchor = new AnchorChainHeads(store, clock);

    // Other test runs share the database: drain whatever they left first.
    await anchor.run();
    const outbox = async () =>
      (
        (await pool.query(
          'SELECT envelope FROM event_outbox WHERE aggregate_id = ? ORDER BY id',
          [chat.conversationId],
        )) as unknown as [
          Array<{ envelope: { payload: Record<string, unknown> } }>,
        ]
      )[0].map((row) => row.envelope.payload);
    const [head] = await store.read((tx) =>
      tx.messages(chat.conversationId, ALL),
    );
    expect(await outbox()).toEqual([
      {
        conversationId: chat.conversationId,
        contractId,
        lastSequence: 1,
        headHash: head.contentHash,
        recordedAt: clock.now().toISOString(),
      },
    ]);

    expect(await anchor.run()).toBe(0);
    expect(await outbox()).toHaveLength(1);
    const [rfqRows] = (await pool.query(
      'SELECT COUNT(*) AS n FROM event_outbox WHERE aggregate_id IN (SELECT conversation_id FROM conversation WHERE rfq_key = ?)',
      [rfqId],
    )) as unknown as [Array<{ n: number }>];
    expect(Number(rfqRows[0].n)).toBe(0);
  });
});
