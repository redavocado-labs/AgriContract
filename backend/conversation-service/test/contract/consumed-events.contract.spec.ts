/**
 * Contract test: the events conversation-service consumes, against
 * contracts/events/golden-flow-events.yaml. Every event of design §5 lists
 * conversation-service as a consumer, and the payload fields the parsers
 * read are declared there, required where the parsers require them.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { load } from 'js-yaml';
import {
  routingKeys,
  producerOf,
} from '../../src/infrastructure/messaging/topology';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/golden-flow-events.yaml',
);

interface EventDef {
  allOf: Array<{
    properties?: {
      eventType: { const: string };
      producer: { const: string };
      payload: {
        required: string[];
        properties: Record<string, { enum?: string[] }>;
        'x-planned-properties'?: Record<string, unknown>;
      };
    };
    'x-consumers'?: string[];
  }>;
}

const events = (
  load(readFileSync(CONTRACT, 'utf8')) as { $defs: Record<string, EventDef> }
).$defs;

const byType = new Map(
  Object.values(events)
    .filter((def) => Array.isArray(def.allOf))
    .map((def) => def.allOf.find((part) => part.properties?.eventType))
    .filter((part) => part !== undefined)
    .map((part) => [part.properties!.eventType.const, part]),
);

/** Fields each parser requires / reads when present. */
const READS: Record<string, { required: string[]; optional?: string[] }> = {
  'contract.created': {
    required: ['contractId', 'listingId'],
    optional: [
      'rfqId',
      'conversationId',
      'buyerOrganizationId',
      'sellerOrganizationId',
    ],
  },
  'contract.signed': { required: ['contractId'] },
  'contract.activated': { required: ['contractId'] },
  'contract.withdrawn': { required: ['contractId'] },
  'contract.terminated': { required: ['contractId', 'terminationType'] },
  'contract.settled': { required: ['contractId'] },
  'contract.activation_failed': { required: ['contractId'] },
  'contract.terms_revised': { required: ['contractId'] },
  'rfq.listing_introduced': {
    required: [
      'introductionId',
      'rfqId',
      'rfqVersion',
      'buyerOrganizationId',
      'sellerOrganizationId',
      'listingId',
      'score',
    ],
  },
  'rfq.updated': { required: ['rfqId', 'rfqVersion', 'buyerOrganizationId'] },
  'rfq.closed': { required: ['rfqId', 'buyerOrganizationId'] },
};

describe.each(routingKeys())('%s (golden-flow-events.yaml)', (routingKey) => {
  const part = byType.get(routingKey);

  it('names conversation-service as a consumer, from the producer this service accepts', () => {
    expect(part).toBeDefined();
    expect(part!['x-consumers']).toContain('conversation-service');
    expect(part!.properties!.producer.const).toBe(producerOf(routingKey));
  });

  it('declares the fields the parser reads, required where the parser requires them', () => {
    const payload = part!.properties!.payload;
    const declared = {
      ...payload.properties,
      ...(payload['x-planned-properties'] ?? {}),
    };
    const reads = READS[routingKey];

    for (const field of reads.required) {
      expect(payload.required).toContain(field);
    }
    for (const field of reads.optional ?? []) {
      expect(Object.keys(declared)).toContain(field);
      expect(payload.required).not.toContain(field);
    }
  });
});

it('contract.terminated has the termination types the parser maps', () => {
  expect(
    byType.get('contract.terminated')!.properties!.payload.properties
      .terminationType.enum,
  ).toEqual([
    'WITHDRAW_OFFER',
    'MUTUAL_TERMINATION',
    'MUTUAL_REPLACEMENT',
    'TERMINATION_FOR_BREACH',
    'TERMINATION_FOR_FORCE_MAJEURE',
    'ACTIVATION_FAILURE',
  ]);
});
