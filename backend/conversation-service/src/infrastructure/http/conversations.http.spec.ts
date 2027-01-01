import { Logger, type INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { APP_FILTER } from '@nestjs/core';
import { Test } from '@nestjs/testing';
import {
  correlationMiddleware,
  currentCorrelationId,
} from '@agricontract/eventing';
import request from 'supertest';
import type { App } from 'supertest/types';
import {
  FakeDisputes,
  FakeListingOwners,
  FakeMemberships,
  FakePush,
  FakeRfqSummaries,
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../../test/support/fakes';
import {
  BUYER_ORG,
  BUYER_USER,
  CONTRACT_ID,
  CONVERSATION_ID,
  IDEMPOTENCY_KEY,
  LISTING_ID,
  OPERATOR_USER,
  RFQ_ID,
  SELLER_ORG,
  SELLER_USER,
  conversation,
  membership,
} from '../../../test/support/fixtures';
import { ConversationUseCases } from '../../application/conversation.use-cases';
import { StaffUseCases } from '../../application/staff.use-cases';
import {
  AdminConversationsController,
  ConversationsController,
} from './conversations.controller';
import { ErrorEnvelopeFilter } from './error-envelope.filter';

const SECRET = 'gateway-secret';

/** A response body, for reading fields in assertions. */
type Body = Record<string, unknown>;
const bodyOf = (res: { body: unknown }): Body => res.body as Body;

describe('conversation HTTP routes', () => {
  let app: INestApplication<App>;
  let store: InMemoryConversationStore;
  let disputes: FakeDisputes;
  let summaries: FakeRfqSummaries;
  let listings: FakeListingOwners;

  const as = (userId: string, roles: string) => ({
    'X-Gateway-Secret': SECRET,
    'X-User-Id': userId,
    'X-User-Role': roles,
  });
  const buyer = as(BUYER_USER, 'BUYER');
  const seller = as(SELLER_USER, 'SELLER');

  beforeEach(async () => {
    store = new InMemoryConversationStore();
    disputes = new FakeDisputes();
    const members = new FakeMemberships();
    members.add(membership(BUYER_USER, BUYER_ORG));
    members.add(membership(SELLER_USER, SELLER_ORG));
    const clock = new FixedClock();
    summaries = new FakeRfqSummaries();
    listings = new FakeListingOwners();
    const moduleRef = await Test.createTestingModule({
      controllers: [ConversationsController, AdminConversationsController],
      providers: [
        {
          provide: ConfigService,
          useValue: {
            get: (key: string) =>
              key === 'gatewaySecret' ? SECRET : undefined,
          },
        },
        {
          provide: ConversationUseCases,
          useValue: new ConversationUseCases(
            store,
            members,
            summaries,
            listings,
            new FakePush(),
            clock,
            new SequentialIds(),
          ),
        },
        {
          provide: StaffUseCases,
          useValue: new StaffUseCases(store, disputes, clock),
        },
        { provide: APP_FILTER, useClass: ErrorEnvelopeFilter },
      ],
    }).compile();
    app = moduleRef.createNestApplication({ logger: false });
    app.use(correlationMiddleware); // as main.ts
    await app.init();
  });

  afterEach(() => app.close());

  it('sends a message: 201 with the ConversationMessage, and 201 again for the same key', async () => {
    store.add(conversation());
    const send = () =>
      request(app.getHttpServer())
        .post(`/api/v1/conversations/${CONVERSATION_ID}/messages`)
        .set(buyer)
        .set('Idempotency-Key', IDEMPOTENCY_KEY)
        .send({ type: 'TEXT', text: 'Chào anh' });

    const first = await send().expect(201);
    expect(first.body).toMatchObject({
      conversationId: CONVERSATION_ID,
      sequence: 1,
      type: 'TEXT',
      text: 'Chào anh',
      contentHash: expect.stringMatching(/^[0-9a-f]{64}$/) as unknown,
    });
    expect(bodyOf(await send().expect(201))).toEqual(first.body);
  });

  it.each([
    [
      'no gateway secret',
      { 'X-User-Id': BUYER_USER, 'X-User-Role': 'BUYER' },
      401,
      'UNAUTHORIZED',
    ],
    [
      'a wrong gateway secret',
      {
        'X-Gateway-Secret': 'x',
        'X-User-Id': BUYER_USER,
        'X-User-Role': 'BUYER',
      },
      401,
      'UNAUTHORIZED',
    ],
    [
      'a user id that is not a UUID',
      as('user-1', 'BUYER'),
      401,
      'UNAUTHORIZED',
    ],
    ['a staff role', as(OPERATOR_USER, 'OPERATOR'), 403, 'ROLE_FORBIDDEN'],
  ])('refuses %s', async (_case, headers, status, code) => {
    const res = await request(app.getHttpServer())
      .get('/api/v1/conversations/unread-count')
      .set(headers)
      .expect(status);

    expect(res.body).toMatchObject({
      status,
      code,
      path: '/api/v1/conversations/unread-count',
    });
    expect(bodyOf(res).traceId).toEqual(expect.any(String));
  });

  it("answers with the gateway's X-Correlation-Id as traceId", async () => {
    const res = await request(app.getHttpServer())
      .get('/api/v1/conversations/unread-count')
      .set('X-Correlation-Id', IDEMPOTENCY_KEY)
      .expect(401);

    expect(bodyOf(res).traceId).toBe(IDEMPOTENCY_KEY);
  });

  it.each([
    ['a body the handler refuses', JSON.stringify({ type: 'TEXT' })],
    ['a body that is not JSON', '{'],
  ])(
    'logs %s under the traceId it answers, never under an id that is not a UUID',
    async (_case, body) => {
      const logged: Array<string | undefined> = [];
      const warn = jest
        .spyOn(Logger.prototype, 'warn')
        .mockImplementation(() => void logged.push(currentCorrelationId()));
      const send = (id: string) =>
        request(app.getHttpServer())
          .post(`/api/v1/conversations/${CONVERSATION_ID}/messages`)
          .set(buyer)
          .set('X-Correlation-Id', id)
          .set('Content-Type', 'application/json')
          .send(body)
          .expect(400);

      const named = bodyOf(await send(IDEMPOTENCY_KEY)).traceId;
      const invalid = bodyOf(await send('trace-123')).traceId;
      warn.mockRestore();

      expect(named).toBe(IDEMPOTENCY_KEY);
      expect(invalid).toMatch(/^[0-9a-f-]{36}$/);
      expect(logged).toEqual([named, invalid]);
    },
  );

  it.each([
    ['without Idempotency-Key', {}, { type: 'TEXT', text: 'x' }],
    [
      'with a body that is not a SendMessageRequest',
      { 'Idempotency-Key': IDEMPOTENCY_KEY },
      { type: 'TEXT' },
    ],
  ])('answers 400 VALIDATION_ERROR %s', async (_case, extra, body) => {
    store.add(conversation());

    const res = await request(app.getHttpServer())
      .post(`/api/v1/conversations/${CONVERSATION_ID}/messages`)
      .set(buyer)
      .set(extra)
      .send(body)
      .expect(400);

    expect(bodyOf(res).code).toBe('VALIDATION_ERROR');
  });

  it('answers 400 for malformed JSON without echoing it', async () => {
    const res = await request(app.getHttpServer())
      .post(`/api/v1/conversations/${CONVERSATION_ID}/messages`)
      .set(buyer)
      .set('Idempotency-Key', IDEMPOTENCY_KEY)
      .set('Content-Type', 'application/json')
      .send('{"type":"TEXT","text":"bí mật')
      .expect(400);

    expect(JSON.stringify(res.body)).not.toContain('bí mật');
  });

  it('opens an RFQ conversation: 201, then 200 with the same one', async () => {
    summaries.owners.set(RFQ_ID, {
      buyerOrganizationId: BUYER_ORG,
      status: 'OPEN',
    });
    listings.sellers.set(LISTING_ID, SELLER_ORG);
    const open = () =>
      request(app.getHttpServer())
        .post('/api/v1/conversations')
        .set(buyer)
        .set('Idempotency-Key', IDEMPOTENCY_KEY)
        .send({ rfqId: RFQ_ID, listingId: LISTING_ID });

    const created = await open().expect(201);
    const again = await open().expect(200);
    expect(bodyOf(again).conversationId).toBe(bodyOf(created).conversationId);
  });

  it('lists, reads, marks read and counts unread', async () => {
    store.add(conversation());
    await request(app.getHttpServer())
      .post(`/api/v1/conversations/${CONVERSATION_ID}/messages`)
      .set(seller)
      .set('Idempotency-Key', IDEMPOTENCY_KEY)
      .send({ type: 'TEXT', text: 'Có hàng' })
      .expect(201);

    const page = await request(app.getHttpServer())
      .get('/api/v1/conversations?size=10')
      .set(buyer)
      .expect(200);
    expect(page.body).toMatchObject({
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
    });
    expect((bodyOf(page).content as unknown[])[0]).toMatchObject({
      conversationId: CONVERSATION_ID,
      unread: 1,
    });

    const messages = await request(app.getHttpServer())
      .get(`/api/v1/conversations/${CONVERSATION_ID}/messages?afterSequence=0`)
      .set(buyer)
      .expect(200);
    expect(
      (messages.body as Array<{ text: string }>).map((m) => m.text),
    ).toEqual(['Có hàng']);

    await request(app.getHttpServer())
      .post(`/api/v1/conversations/${CONVERSATION_ID}/read`)
      .set(buyer)
      .set('Idempotency-Key', IDEMPOTENCY_KEY)
      .send({ lastReadSequence: 1 })
      .expect(204);
    expect(
      (
        await request(app.getHttpServer())
          .get('/api/v1/conversations/unread-count')
          .set(buyer)
          .expect(200)
      ).body,
    ).toEqual({ unread: 0 });
  });

  it.each([['size=101'], ['page=-1'], ['rfqId=abc']])(
    'refuses the list query %s (400)',
    async (query) => {
      await request(app.getHttpServer())
        .get(`/api/v1/conversations?${query}`)
        .set(buyer)
        .expect(400);
    },
  );

  it('a conversation of others is 404', async () => {
    store.add(
      conversation({
        buyerOrganizationId: '99999999-9999-4999-8999-999999999999',
      }),
    );

    const res = await request(app.getHttpServer())
      .get(`/api/v1/conversations/${CONVERSATION_ID}`)
      .set(buyer)
      .expect(404);
    expect(bodyOf(res).code).toBe('CONVERSATION_NOT_FOUND');
  });

  describe('admin', () => {
    const operator = as(OPERATOR_USER, 'OPERATOR');

    beforeEach(() => {
      store.add(conversation({ kind: 'CONTRACT' }));
      store.state.contracts.set(CONTRACT_ID, {
        contractId: CONTRACT_ID,
        conversationId: CONVERSATION_ID,
        status: 'ACTIVE',
      });
    });

    it('finds the conversation of a contract', async () => {
      const res = await request(app.getHttpServer())
        .get(`/api/v1/admin/conversations?contractId=${CONTRACT_ID}`)
        .set(operator)
        .expect(200);
      expect(res.body).toEqual([
        expect.objectContaining({ conversationId: CONVERSATION_ID }),
      ]);
      await request(app.getHttpServer())
        .get('/api/v1/admin/conversations')
        .set(operator)
        .expect(400);
    });

    it('reads during a dispute with a reason, 409 without one, 503 when contract-service is down', async () => {
      const url = `/api/v1/admin/conversations/${CONVERSATION_ID}/messages`;
      const reason = encodeURIComponent('Xem trao đổi về khối lượng đợt 1');

      await request(app.getHttpServer()).get(url).set(operator).expect(400);
      const read = (status: number) =>
        request(app.getHttpServer())
          .get(`${url}?reason=${reason}`)
          .set(operator)
          .expect(status);
      expect(bodyOf(await read(409)).code).toBe('NO_OPEN_DISPUTE');

      disputes.unavailable = true;
      expect(bodyOf(await read(503)).code).toBe('DEPENDENCY_UNAVAILABLE');

      disputes.unavailable = false;
      disputes.open.add(CONTRACT_ID);
      await request(app.getHttpServer())
        .get(`${url}?reason=${reason}`)
        .set(operator)
        .expect(200);
      expect(store.state.audits).toHaveLength(1);
    });

    it('is closed to BUYER and SELLER', async () => {
      await request(app.getHttpServer())
        .get(`/api/v1/admin/conversations?contractId=${CONTRACT_ID}`)
        .set(buyer)
        .expect(403);
    });
  });
});
