/**
 * Contract test: the parsers of `mutualReplacementProposedRequested` (D128)
 * and `evidenceDocumentRequestRequested` (D135) against
 * contracts/events/notification-commands.yaml, read from the repository. If
 * the contract changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  EVIDENCE_DOCUMENT_REQUEST_FIELDS,
  EVIDENCE_DOCUMENT_REQUEST_REQUESTED,
  MUTUAL_REPLACEMENT_PROPOSED_FIELDS,
  MUTUAL_REPLACEMENT_PROPOSED_REQUESTED,
  parseEvidenceDocumentRequestRequested,
  parseMutualReplacementProposedRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  CONTRACT_PARTIES,
  EVIDENCE_DOCUMENT_REQUEST_STAGES,
} from '../../src/application/commands';
import {
  evidenceEnvelope,
  evidencePayload,
  replacementEnvelope,
  replacementPayload,
} from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

interface CommandProperties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    properties: Record<string, { enum?: string[] }>;
  };
}

const contract = load(readFileSync(CONTRACT, 'utf8')) as {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
};

const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);

const schemaOf = (def: string): CommandProperties => {
  const { allOf } = contract.$defs[def] as {
    allOf: Array<{ properties?: CommandProperties }>;
  };
  const own = allOf.find((part) => part.properties?.payload)?.properties;
  if (!own) throw new Error(`${def} declares no payload`);
  return own;
};

/** The whole document, so $ref and $defs resolve as they do for the publisher. */
const validatorOf = (def: string) =>
  ajv.compile({
    ...contract,
    $id: def,
    oneOf: undefined,
    allOf: [{ $ref: `#/$defs/${def}` }],
  });

/** Whether the contract, then the parser, accept the message as sent (JSON drops undefined). */
const verdicts = (
  accepts: (message: unknown) => unknown,
  parse: (body: Buffer) => unknown,
  envelope: Record<string, unknown>,
): [unknown, boolean] => {
  const text = JSON.stringify(envelope);
  let parsed = true;
  try {
    parse(Buffer.from(text));
  } catch (err) {
    // Anything else would be retried instead of dead-lettered at once.
    if (!(err instanceof NonRetryableError)) throw err;
    parsed = false;
  }
  return [accepts(JSON.parse(text)), parsed];
};

const sorted = (values: readonly string[] = []) => [...values].sort();

type Case = [string, Record<string, unknown>];

const COMMANDS = [
  {
    def: 'mutualReplacementProposedRequested',
    parse: parseMutualReplacementProposedRequested,
    eventType: MUTUAL_REPLACEMENT_PROPOSED_REQUESTED,
    producer: 'contract-service',
    fields: MUTUAL_REPLACEMENT_PROPOSED_FIELDS,
    envelope: replacementEnvelope,
    payload: replacementPayload,
    enumField: 'proposedBy',
    enumValues: CONTRACT_PARTIES,
    dedup: `eventId + recipient.email + ${COMMAND_KINDS.mutualReplacementProposed.notificationType}`,
    accepted: [
      ['instants with an offset', { expiresAt: '2026-12-04T10:00:00+07:00' }],
    ] as Case[],
    rejected: [
      ['a date without time', { proposedAt: '2026-12-01' }],
      ['a proposal number', { proposalNumber: 1 }],
    ] as Case[],
  },
  {
    def: 'evidenceDocumentRequestRequested',
    parse: parseEvidenceDocumentRequestRequested,
    eventType: EVIDENCE_DOCUMENT_REQUEST_REQUESTED,
    producer: 'audit-service',
    fields: EVIDENCE_DOCUMENT_REQUEST_FIELDS,
    envelope: evidenceEnvelope,
    payload: evidencePayload,
    enumField: 'stage',
    enumValues: EVIDENCE_DOCUMENT_REQUEST_STAGES,
    dedup: 'requestId + stage + recipient.email',
    accepted: [] as Case[],
    rejected: [
      ['a requestId that is not a UUID', { requestId: 'request-1' }],
      ['the reason of the request', { reason: 'The EU authority asked.' }],
    ] as Case[],
  },
];

describe.each(COMMANDS)('$def contract (notification-commands.yaml)', (c) => {
  const schema = schemaOf(c.def);
  const accepts = validatorOf(c.def);

  it('is consumed by this service under the names and dedup key the code uses', () => {
    expect(contract.oneOf).toContainEqual({ $ref: `#/$defs/${c.def}` });
    expect(contract.$defs[c.def]['x-consumers']).toEqual([
      'notification-service',
    ]);
    expect(schema.eventType.const).toBe(c.eventType);
    expect(schema.producer.const).toBe(c.producer);
    expect(contract.$defs[c.def]['x-deduplication-key']).toBe(c.dedup);
  });

  it('declares exactly the payload fields and enum values the parser reads', () => {
    const { properties, required } = schema.payload;
    expect(sorted(Object.keys(properties))).toEqual(sorted(c.fields));
    expect(sorted(required)).toEqual(sorted(c.fields));
    expect(sorted(properties[c.enumField].enum)).toEqual(sorted(c.enumValues));
  });

  it.each<Case>([
    ['the command, as published', {}],
    ...c.enumValues.map((v): Case => [v, { [c.enumField]: v }]),
    ...c.accepted,
  ])('accepts %s on both sides', (_case, patch) => {
    const message = c.envelope({ payload: c.payload(patch) });
    expect(verdicts(accepts, c.parse, message)).toEqual([true, true]);
  });

  it.each<Case>([
    ...c.fields.map((f): Case => [
      `a missing ${f}`,
      { payload: c.payload({ [f]: undefined }) },
    ]),
    ...c.rejected.map(([name, patch]): Case => [
      name,
      { payload: c.payload(patch) },
    ]),
    [
      'an unknown enum value',
      { payload: c.payload({ [c.enumField]: 'OTHER' }) },
    ],
    ['no recipients', { payload: c.payload({ recipients: [] }) }],
    ['another producer', { producer: 'escrow-service' }],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects %s on both sides', (_case, overrides) => {
    const message = c.envelope(overrides);
    expect(verdicts(accepts, c.parse, message)).toEqual([false, false]);
  });
});
