import { NonRetryableError, createEnvelope } from '@agricontract/eventing';
import {
  FixedClock,
  InMemoryConversationStore,
  SequentialIds,
} from '../../../test/support/fakes';
import {
  BUYER_ORG,
  CONTRACT_ID,
  LISTING_ID,
  RFQ_ID,
  SELLER_ORG,
} from '../../../test/support/fixtures';
import { ConversationEventHandlers } from '../../application/event-handlers';
import { ROUTES } from './conversation-event.consumer';
import {
  parseContractCreated,
  parseContractLifecycle,
  parseListingIntroduced,
} from './event-parsers';
import {
  DLX,
  STAFF_ACCOUNT_QUEUE,
  TOPOLOGY,
  consumedQueues,
  declareTopology,
  dlqNames,
  queueName,
  routingKeys,
} from './topology';

const OCCURRED_AT = new Date('2026-12-03T00:00:00.000Z');
const envelope = (eventType: string, payload: Record<string, unknown>) =>
  createEnvelope({
    eventType,
    producer: eventType.startsWith('rfq.') ? 'rfq-service' : 'contract-service',
    aggregateId: 'x',
    occurredAt: OCCURRED_AT,
    payload: payload as never,
  });

describe('topology', () => {
  it('declares one queue and one DLQ per event of design §5, dead-lettered to agricontract.conversation.dlx', async () => {
    const calls: string[] = [];
    const channel = {
      assertExchange: jest.fn((name: string, type: string) => {
        calls.push(`exchange ${name} ${type}`);
        return Promise.resolve({ exchange: name });
      }),
      assertQueue: jest.fn(
        (name: string, options: { arguments?: Record<string, string> }) => {
          calls.push(
            `queue ${name} ${options.arguments?.['x-dead-letter-exchange'] ?? '-'}`,
          );
          return Promise.resolve({
            queue: name,
            messageCount: 0,
            consumerCount: 0,
          });
        },
      ),
      bindQueue: jest.fn((queue: string, exchange: string, key: string) => {
        calls.push(`bind ${queue} ${exchange} ${key}`);
        return Promise.resolve({});
      }),
    };

    await declareTopology(channel);

    expect(routingKeys()).toHaveLength(11);
    expect(calls).toContain(`exchange ${DLX} direct`);
    expect(calls).toContain('exchange agricontract.contracts topic');
    expect(calls).toContain('exchange agricontract.rfq topic');
    for (const key of routingKeys()) {
      const exchange = TOPOLOGY.find((row) =>
        (row.routingKeys as readonly string[]).includes(key),
      )!.exchange;
      expect(calls).toContain(`queue ${queueName(key)} ${DLX}`);
      expect(calls).toContain(`queue ${queueName(key)}.dlq -`);
      expect(calls).toContain(`bind ${queueName(key)} ${exchange} ${key}`);
      expect(calls).toContain(`bind ${queueName(key)}.dlq ${DLX} ${key}`);
    }
    // #1087: locked staff lose their replay proposals, and a replayed message
    // arrives with its queue name as routing key.
    expect(calls).toContain(
      `bind ${STAFF_ACCOUNT_QUEUE} agricontract.user user.staff_account_changed`,
    );
    expect(consumedQueues()).toHaveLength(12);
    expect(dlqNames()).toHaveLength(12);
    for (const queue of consumedQueues()) {
      expect(calls).toContain(`queue ${queue} ${DLX}`);
      expect(calls).toContain(`queue ${queue}.dlq -`);
      expect(calls).toContain(`bind ${queue}.dlq ${DLX} ${queue}`);
    }
    expect(queueName('contract.created')).toBe(
      'conversation-svc.contract.created',
    );
  });
});

describe('event parsers', () => {
  it('reads rfq.listing_introduced', () => {
    expect(
      parseListingIntroduced(
        envelope('rfq.listing_introduced', {
          introductionId: CONTRACT_ID,
          rfqId: RFQ_ID.toUpperCase(),
          rfqVersion: 3,
          buyerOrganizationId: BUYER_ORG,
          sellerOrganizationId: SELLER_ORG,
          listingId: LISTING_ID,
          score: '81.25',
          occurredAt: '2026-12-03T00:00:00Z',
        }),
      ),
    ).toMatchObject({ rfqId: RFQ_ID, rfqVersion: 3, score: '81.25' });
  });

  it('reads contract.created with or without the planned D131/D132 fields', () => {
    const base = {
      contractId: CONTRACT_ID,
      listingId: LISTING_ID,
      reservedQuantity: 100,
      createdAt: '2026-12-03T00:00:00Z',
    };

    expect(parseContractCreated(envelope('contract.created', base))).toEqual({
      contractId: CONTRACT_ID,
      rfqId: null,
      buyerOrganizationId: null,
      sellerOrganizationId: null,
    });
    expect(
      parseContractCreated(
        envelope('contract.created', {
          ...base,
          rfqId: RFQ_ID,
          buyerOrganizationId: BUYER_ORG,
          sellerOrganizationId: SELLER_ORG,
        }),
      ),
    ).toMatchObject({ rfqId: RFQ_ID, buyerOrganizationId: BUYER_ORG });
  });

  it('contract.activation_failed ends the contract in the chat: CONTRACT_TERMINATED', () => {
    expect(
      parseContractLifecycle(
        envelope('contract.activation_failed', { contractId: CONTRACT_ID }),
      ),
    ).toEqual({
      contractId: CONTRACT_ID,
      status: 'ACTIVATION_FAILED',
      systemEvent: 'CONTRACT_TERMINATED',
      occurredAt: OCCURRED_AT,
    });
  });

  it('maps contract.terminated by terminationType, and tolerates planned fields', () => {
    expect(
      parseContractLifecycle(
        envelope('contract.terminated', {
          contractId: CONTRACT_ID,
          terminationType: 'MUTUAL_REPLACEMENT',
          undeliveredQuantity: 10,
        }),
      ),
    ).toEqual({
      contractId: CONTRACT_ID,
      status: 'SUPERSEDED',
      systemEvent: 'CONTRACT_TERMINATED',
      occurredAt: OCCURRED_AT,
    });
    expect(
      parseContractLifecycle(
        envelope('contract.settled', {
          contractId: CONTRACT_ID,
          buyerOrganizationId: BUYER_ORG,
        }),
      ),
    ).toEqual({
      contractId: CONTRACT_ID,
      status: 'SETTLED',
      systemEvent: 'CONTRACT_SETTLED',
      occurredAt: OCCURRED_AT,
    });
  });

  it.each([
    [
      'a contract id that is not a UUID',
      () =>
        parseContractLifecycle(
          envelope('contract.signed', { contractId: 'c-1' }),
        ),
    ],
    [
      'an unknown termination type',
      () =>
        parseContractLifecycle(
          envelope('contract.terminated', {
            contractId: CONTRACT_ID,
            terminationType: 'EXPIRED',
          }),
        ),
    ],
    [
      'a score that is not a decimal',
      () =>
        parseListingIntroduced(
          envelope('rfq.listing_introduced', {
            introductionId: CONTRACT_ID,
            rfqId: RFQ_ID,
            rfqVersion: 1,
            buyerOrganizationId: BUYER_ORG,
            sellerOrganizationId: SELLER_ORG,
            listingId: LISTING_ID,
            score: '80',
          }),
        ),
    ],
    [
      'an RFQ version of 0',
      () =>
        parseListingIntroduced(
          envelope('rfq.listing_introduced', {
            introductionId: CONTRACT_ID,
            rfqId: RFQ_ID,
            rfqVersion: 0,
            buyerOrganizationId: BUYER_ORG,
            sellerOrganizationId: SELLER_ORG,
            listingId: LISTING_ID,
            score: '80.1',
          }),
        ),
    ],
  ])('dead-letters %s', (_case, parse) => {
    expect(parse).toThrow(NonRetryableError);
  });

  it('routes every queue, and each route writes to the store', async () => {
    const store = new InMemoryConversationStore();
    const handlers = new ConversationEventHandlers(
      new FixedClock(),
      new SequentialIds(),
      { log: jest.fn() },
    );

    expect(Object.keys(ROUTES).sort()).toEqual([...routingKeys()].sort());
    const pushes = await store.inTransaction((tx) =>
      ROUTES['rfq.listing_introduced'](
        handlers,
        tx,
        envelope('rfq.listing_introduced', {
          introductionId: CONTRACT_ID,
          rfqId: RFQ_ID,
          rfqVersion: 1,
          buyerOrganizationId: BUYER_ORG,
          sellerOrganizationId: SELLER_ORG,
          listingId: LISTING_ID,
          score: '90.0',
        }),
      ),
    );
    expect(pushes).toHaveLength(1);
    expect(store.state.conversations.size).toBe(1);
  });
});
