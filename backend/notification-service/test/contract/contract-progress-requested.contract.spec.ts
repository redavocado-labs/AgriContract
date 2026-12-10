/**
 * Contract test: the three D147 commands of contract-service
 * (`contractOfferReceivedRequested`, `contractSignatureRecordedRequested`,
 * `contractActivatedRequested` of contracts/events/notification-commands.yaml)
 * against their parsers: what the contract accepts the code accepts, and the
 * other way round, for a valid command and for each broken field.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  CONTRACT_ACTIVATED_FIELDS,
  CONTRACT_OFFER_RECEIVED_FIELDS,
  CONTRACT_SIGNATURE_RECORDED_FIELDS,
  parseContractActivatedRequested,
  parseContractOfferReceivedRequested,
  parseContractSignatureRecordedRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import { COMMAND_ROUTING_KEYS } from '../../src/infrastructure/messaging/topology';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);
const contract = load(readFileSync(CONTRACT, 'utf8')) as Record<
  string,
  unknown
>;
const defs = contract.$defs as Record<
  string,
  { allOf: Array<{ properties?: { payload?: { required: string[] } } }> }
>;
const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
const accepts = (def: string) =>
  ajv.compile({
    ...contract,
    // One compile per command: without $id, ajv does not register the document twice.
    $id: undefined,
    oneOf: undefined,
    allOf: [{ $ref: `#/$defs/${def}` }],
  });

const CONTRACT_ID = '3f1b9c7e-5d2a-4c8b-9e1f-7a6b5c4d3e2f';
const HASH = 'a'.repeat(64);
const RECIPIENT = {
  userId: '9d4e5f6a-7b8c-4d9e-9f0a-2b3c4d5e6f7a',
  email: 'seller@example.test',
  role: 'SELLER',
};

const envelope = (eventType: string, payload: Record<string, unknown>) => ({
  eventId: '1d2c3b4a-5f6e-4d7c-8b9a-0f1e2d3c4b5a',
  eventType,
  eventVersion: 1,
  occurredAt: '2026-12-11T03:00:00Z',
  producer: 'contract-service',
  aggregateId: CONTRACT_ID,
  correlationId: CONTRACT_ID,
  causationId: null,
  payload,
});

const CASES = [
  {
    def: 'contractOfferReceivedRequested',
    eventType: 'notification.contract_offer_received_requested',
    fields: CONTRACT_OFFER_RECEIVED_FIELDS,
    parse: parseContractOfferReceivedRequested,
    payload: {
      contractId: CONTRACT_ID,
      recipients: [RECIPIENT],
      reason: 'TERMS_REVISED',
      changedBy: 'BUYER',
      changedAt: '2026-12-11T03:00:00Z',
      signedContentHash: HASH,
    },
    broken: {
      reason: 'OTHER',
      changedBy: 'ADMIN',
      changedAt: 'yesterday',
      signedContentHash: 'ABC',
    },
  },
  {
    def: 'contractSignatureRecordedRequested',
    eventType: 'notification.contract_signature_recorded_requested',
    fields: CONTRACT_SIGNATURE_RECORDED_FIELDS,
    parse: parseContractSignatureRecordedRequested,
    payload: {
      contractId: CONTRACT_ID,
      recipients: [RECIPIENT],
      signedBy: 'SELLER',
      signedAt: '2026-12-11T03:00:00Z',
      signedContentHash: HASH,
    },
    broken: { signedBy: 'BOTH', signedAt: 42, contractId: 'x' },
  },
  {
    def: 'contractActivatedRequested',
    eventType: 'notification.contract_activated_requested',
    fields: CONTRACT_ACTIVATED_FIELDS,
    parse: parseContractActivatedRequested,
    payload: {
      contractId: CONTRACT_ID,
      recipients: [RECIPIENT],
      activatedAt: '2026-12-11T03:00:00Z',
      firstMilestoneId: null,
    },
    broken: { firstMilestoneId: 'm-1', activatedAt: null },
  },
] as const;

describe.each(CASES)(
  '$def (D147)',
  ({ def, eventType, fields, parse, payload, broken }) => {
    const contractAccepts = accepts(def);
    const codeAccepts = (message: unknown): boolean => {
      try {
        parse(Buffer.from(JSON.stringify(message)));
        return true;
      } catch (err) {
        if (err instanceof NonRetryableError) return false;
        throw err;
      }
    };

    it('is consumed: it has a queue', () => {
      expect(COMMAND_ROUTING_KEYS).toContain(eventType);
    });

    it('reads exactly the payload fields the contract requires', () => {
      const own = defs[def].allOf.find((p) => p.properties?.payload);
      expect([...fields].sort()).toEqual(
        [...own!.properties!.payload!.required].sort(),
      );
    });

    it('accepts a valid command on both sides', () => {
      const message = envelope(eventType, payload);
      expect(contractAccepts(message)).toBe(true);
      expect(codeAccepts(message)).toBe(true);
    });

    it.each(Object.entries(broken))(
      'rejects %s on both sides',
      (field: string, value: unknown) => {
        const message = envelope(eventType, { ...payload, [field]: value });
        expect(contractAccepts(message)).toBe(false);
        expect(codeAccepts(message)).toBe(false);
      },
    );

    it('rejects an unknown property and a missing one on both sides', () => {
      for (const p of [
        { ...payload, extra: 1 },
        Object.fromEntries(
          Object.entries(payload).filter(([k]) => k !== 'contractId'),
        ),
      ]) {
        const message = envelope(eventType, p);
        expect(contractAccepts(message)).toBe(false);
        expect(codeAccepts(message)).toBe(false);
      }
    });

    it('names a kind whose eventType is this command', () => {
      const kinds = Object.values(COMMAND_KINDS).filter(
        (k) => k.eventType === eventType,
      );
      expect(kinds.length).toBeGreaterThan(0);
    });
  },
);
