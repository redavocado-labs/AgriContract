/**
 * Contract test: conversation.chain_head_recorded as conversation-service
 * writes it to the outbox, against conversationChainHeadRecorded of
 * contracts/events/golden-flow-events.yaml (with event-envelope.yaml).
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { load } from 'js-yaml';
import {
  CHAIN_HEAD_RECORDED,
  chainHeadEnvelope,
} from '../../src/infrastructure/messaging/chain-head-envelope';

const CONTRACTS = join(__dirname, '../../../../contracts/events');
const events = load(
  readFileSync(join(CONTRACTS, 'golden-flow-events.yaml'), 'utf8'),
) as { $id: string; oneOf: unknown };
const envelope = load(
  readFileSync(join(CONTRACTS, 'event-envelope.yaml'), 'utf8'),
) as object;

const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
ajv.addSchema(envelope);
ajv.addSchema({ ...events, oneOf: undefined });
const accepts = ajv.getSchema(
  `${events.$id}#/$defs/conversationChainHeadRecorded`,
)!;

describe('conversation.chain_head_recorded (D151)', () => {
  const head = {
    conversationId: '00000000-0000-4000-8000-000000000001',
    contractId: '33333333-3333-4333-8333-333333333333',
    lastSequence: 7,
    headHash: 'a'.repeat(64),
    recordedAt: new Date('2026-12-11T03:00:00.000Z'),
  };

  it('is accepted by the contract, from conversation-service', () => {
    const event = chainHeadEnvelope(head);

    expect(accepts(event)).toBe(true);
    expect(event).toMatchObject({
      eventType: CHAIN_HEAD_RECORDED,
      producer: 'conversation-service',
      aggregateId: head.conversationId,
      payload: { ...head, recordedAt: '2026-12-11T03:00:00.000Z' },
    });
  });

  it('a head without messages is refused by the contract', () => {
    expect(accepts(chainHeadEnvelope({ ...head, lastSequence: 0 }))).toBe(
      false,
    );
  });
});
