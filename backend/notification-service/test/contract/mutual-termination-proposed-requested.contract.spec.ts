/**
 * Contract test: parseMutualTerminationProposedRequested against
 * `mutualTerminationProposedRequested` of
 * contracts/events/notification-commands.yaml (D105), read from the
 * repository. If the contract changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  MUTUAL_TERMINATION_PROPOSED_FIELDS,
  MUTUAL_TERMINATION_PROPOSED_REQUESTED,
  parseMutualTerminationProposedRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  MUTUAL_TERMINATION_MAX_PROPOSALS,
  MUTUAL_TERMINATION_PROPOSERS,
} from '../../src/application/commands';
import { proposalEnvelope, proposalPayload } from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

const DEF = 'mutualTerminationProposedRequested';

interface Schema {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
}

interface ProposalProperties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    properties: Record<string, unknown> & {
      proposedBy: { enum: string[] };
      proposalNumber: { type: string; minimum: number; maximum: number };
    };
  };
}

const contract = load(readFileSync(CONTRACT, 'utf8')) as Schema;

const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
// The whole document, so $ref and $defs resolve as they do for the publisher.
const contractAccepts = ajv.compile({
  ...contract,
  oneOf: undefined,
  allOf: [{ $ref: `#/$defs/${DEF}` }],
});

const codeAccepts = (message: unknown): boolean => {
  try {
    parseMutualTerminationProposedRequested(
      Buffer.from(JSON.stringify(message)),
    );
    return true;
  } catch (err) {
    if (err instanceof NonRetryableError) return false;
    throw err;
  }
};

/** The command's own properties, for the field-level assertions. */
const proposalSchema = (): ProposalProperties => {
  const def = contract.$defs[DEF] as {
    allOf: Array<{ properties?: ProposalProperties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) throw new Error(`${DEF} declares no payload`);
  return own.properties;
};

describe('mutualTerminationProposedRequested contract (notification-commands.yaml)', () => {
  const schema = proposalSchema();

  it('is a command of the contract, consumed by this service', () => {
    expect(contract.oneOf).toContainEqual({ $ref: `#/$defs/${DEF}` });
    expect(contract.$defs[DEF]['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType and producer the parser and the kind use', () => {
    expect(schema.eventType.const).toBe(MUTUAL_TERMINATION_PROPOSED_REQUESTED);
    expect(schema.eventType.const).toBe(
      COMMAND_KINDS.mutualTerminationProposed.eventType,
    );
    expect(schema.producer.const).toBe('contract-service');
  });

  it('dedups on the notification type the kind records', () => {
    expect(contract.$defs[DEF]['x-deduplication-key']).toContain(
      COMMAND_KINDS.mutualTerminationProposed.notificationType,
    );
  });

  it('declares exactly the payload fields the parser reads, all required', () => {
    expect(Object.keys(schema.payload.properties).sort()).toEqual(
      [...MUTUAL_TERMINATION_PROPOSED_FIELDS].sort(),
    );
    expect([...schema.payload.required].sort()).toEqual(
      [...MUTUAL_TERMINATION_PROPOSED_FIELDS].sort(),
    );
  });

  it('declares exactly the proposers and the proposal bounds the code uses', () => {
    expect([...schema.payload.properties.proposedBy.enum].sort()).toEqual(
      [...MUTUAL_TERMINATION_PROPOSERS].sort(),
    );
    expect(schema.payload.properties.proposalNumber).toMatchObject({
      type: 'integer',
      minimum: 1,
      maximum: MUTUAL_TERMINATION_MAX_PROPOSALS,
    });
  });

  /*
   * Both directions: a message the contract accepts but the parser rejects
   * would dead-letter a valid command; one the parser accepts but the
   * contract rejects would send an email no publisher promised.
   */
  it.each<[string, Record<string, unknown>]>([
    ['a proposal, as published', {}],
    ['a seller proposal', { proposedBy: 'SELLER' }],
    ['the third proposal', { proposalNumber: 3 }],
    ['an integral number written as 2.0', { proposalNumber: 2.0 }],
    [
      'an OPERATOR recipient without a platform id',
      {
        recipients: [
          { userId: null, email: 'ops@proposal.test', role: 'OPERATOR' },
        ],
      },
    ],
    [
      'instants with an offset',
      {
        proposedAt: '2026-12-01T10:00:00+07:00',
        expiresAt: '2026-12-04T10:00:00+07:00',
      },
    ],
  ])('accepts %s on both sides', (_case, patch) => {
    const message = proposalEnvelope({ payload: proposalPayload(patch) });

    expect(contractAccepts(message)).toBe(true);
    expect(codeAccepts(message)).toBe(true);
  });

  it.each<[string, Record<string, unknown>]>([
    ['an unknown payload field', { payload: proposalPayload({ note: 'x' }) }],
    ['no recipients', { payload: proposalPayload({ recipients: [] }) }],
    [
      'a proposer outside the enum',
      { payload: proposalPayload({ proposedBy: 'OPERATOR' }) },
    ],
    [
      'a lower-case proposer',
      { payload: proposalPayload({ proposedBy: 'buyer' }) },
    ],
    ['proposal 0', { payload: proposalPayload({ proposalNumber: 0 }) }],
    ['proposal 4', { payload: proposalPayload({ proposalNumber: 4 }) }],
    ['proposal 1.5', { payload: proposalPayload({ proposalNumber: 1.5 }) }],
    [
      'a proposal number as a string',
      { payload: proposalPayload({ proposalNumber: '1' }) },
    ],
    [
      'a missing expiresAt',
      { payload: proposalPayload({ expiresAt: undefined }) },
    ],
    [
      'a date without time',
      { payload: proposalPayload({ proposedAt: '2026-12-01' }) },
    ],
    [
      'a contractId that is not a UUID',
      { payload: proposalPayload({ contractId: 'contract-1' }) },
    ],
    ['another producer', { producer: 'escrow-service' }],
    [
      'the terminated command eventType',
      { eventType: 'notification.contract_terminated_requested' },
    ],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects %s on both sides', (_case, overrides) => {
    // JSON drops undefined, so a field set to undefined is a missing field.
    const message = JSON.parse(
      JSON.stringify(proposalEnvelope(overrides)),
    ) as Record<string, unknown>;

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });
});
