/**
 * Contract test: parseLevel2CommissionRequested against
 * `level2CommissionRequested` of contracts/events/notification-commands.yaml
 * (frozen by D114/D115, #776), read from the repository. If the contract
 * changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  LEVEL2_COMMISSION_FIELDS,
  LEVEL2_COMMISSION_REQUESTED,
  LEVEL2_CONTRACT_CONTEXT_FIELDS,
  parseLevel2CommissionRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  LEVEL2_COMMODITIES,
  LEVEL2_CONTESTING_ROLES,
  LEVEL2_ISSUE_TYPES,
} from '../../src/application/commands';
import {
  LEVEL2_BUYER,
  LEVEL2_ORG_RECIPIENT,
  LEVEL2_SELLER,
  level2Envelope,
  level2Payload,
} from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

interface Schema {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
}

interface ContextSchema {
  required: string[];
  additionalProperties: boolean;
  properties: Record<string, { enum: string[] }>;
}

interface Level2Properties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    additionalProperties: boolean;
    properties: Record<string, unknown> & { contractContext: ContextSchema };
  };
}

const contract = load(readFileSync(CONTRACT, 'utf8')) as Schema;

const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
// The whole document, so $ref and $defs resolve as they do for the publisher.
const contractAccepts = ajv.compile({
  ...contract,
  oneOf: undefined,
  allOf: [{ $ref: '#/$defs/level2CommissionRequested' }],
});

const codeAccepts = (message: unknown): boolean => {
  try {
    parseLevel2CommissionRequested(Buffer.from(JSON.stringify(message)));
    return true;
  } catch (err) {
    if (err instanceof NonRetryableError) return false;
    throw err;
  }
};

/** The command's own properties, for the field-level assertions. */
const level2Schema = (): Level2Properties => {
  const def = contract.$defs.level2CommissionRequested as {
    allOf: Array<{ properties?: Level2Properties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) {
    throw new Error('level2CommissionRequested declares no payload');
  }
  return own.properties;
};

/** JSON drops undefined, so a field set to undefined is a missing field. */
const sent = (message: Record<string, unknown>): Record<string, unknown> =>
  JSON.parse(JSON.stringify(message)) as Record<string, unknown>;

const context = (patch: Record<string, unknown>) => ({
  contractContext: {
    commodity: 'COFFEE',
    issueType: 'QUALITY',
    contestedByRole: 'SELLER',
    ...patch,
  },
});

describe('level2CommissionRequested contract (notification-commands.yaml)', () => {
  const schema = level2Schema();
  const contextSchema = schema.payload.properties.contractContext;

  it('is a command of the contract, from inspection-service to this service', () => {
    expect(contract.oneOf).toContainEqual({
      $ref: '#/$defs/level2CommissionRequested',
    });
    expect(contract.$defs.level2CommissionRequested['x-publisher']).toBe(
      'inspection-service',
    );
    expect(contract.$defs.level2CommissionRequested['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType and producer the parser and the kinds use', () => {
    expect(schema.eventType.const).toBe(LEVEL2_COMMISSION_REQUESTED);
    for (const kind of [
      COMMAND_KINDS.level2CommissionRequest,
      COMMAND_KINDS.level2CommissionNotice,
    ]) {
      expect(kind.eventType).toBe(schema.eventType.const);
    }
    expect(schema.producer.const).toBe('inspection-service');
  });

  it('declares exactly the payload fields the parser reads, all required, nothing else', () => {
    expect(Object.keys(schema.payload.properties).sort()).toEqual(
      [...LEVEL2_COMMISSION_FIELDS].sort(),
    );
    expect([...schema.payload.required].sort()).toEqual(
      [...LEVEL2_COMMISSION_FIELDS].sort(),
    );
    expect(schema.payload.additionalProperties).toBe(false);
  });

  it('declares a closed contractContext of exactly the enums the code accepts', () => {
    expect(contextSchema.additionalProperties).toBe(false);
    expect(Object.keys(contextSchema.properties).sort()).toEqual(
      [...LEVEL2_CONTRACT_CONTEXT_FIELDS].sort(),
    );
    expect([...contextSchema.required].sort()).toEqual(
      [...LEVEL2_CONTRACT_CONTEXT_FIELDS].sort(),
    );
    expect(contextSchema.properties.commodity.enum).toEqual([
      ...LEVEL2_COMMODITIES,
    ]);
    expect([...contextSchema.properties.issueType.enum].sort()).toEqual(
      [...LEVEL2_ISSUE_TYPES].sort(),
    );
    expect([...contextSchema.properties.contestedByRole.enum].sort()).toEqual(
      [...LEVEL2_CONTESTING_ROLES].sort(),
    );
  });

  it.each([
    ['a quality commission contested by the seller, as published', {}],
    [
      'a quantity commission contested by the buyer',
      context({ issueType: 'QUANTITY', contestedByRole: 'BUYER' }),
    ],
    [
      'the recipients in another order',
      {
        recipients: [
          { ...LEVEL2_SELLER },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_ORG_RECIPIENT },
        ],
      },
    ],
    [
      'instants with an offset',
      {
        requestedAt: '2026-12-01T10:00:00+07:00',
        reportDueAt: '2026-12-15T10:00:00+07:00',
      },
    ],
  ])('accepts %s on both sides', (_case, patch) => {
    const message = sent(level2Envelope({ payload: level2Payload(patch) }));

    expect(contractAccepts(message)).toBe(true);
    expect(codeAccepts(message)).toBe(true);
  });

  /*
   * Both directions: a message the contract accepts but the parser rejects
   * would dead-letter a valid command; one the parser accepts but the
   * contract rejects would send an email no publisher promised.
   */
  it.each([
    [
      'two recipients',
      { recipients: [{ ...LEVEL2_ORG_RECIPIENT }, { ...LEVEL2_BUYER }] },
    ],
    [
      'four recipients',
      {
        recipients: [
          { ...LEVEL2_ORG_RECIPIENT },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_SELLER },
          { ...LEVEL2_SELLER, role: 'OPERATOR' },
        ],
      },
    ],
    ['no recipient', { recipients: [] }],
    [
      'a recipient with an extra property',
      {
        recipients: [
          { ...LEVEL2_ORG_RECIPIENT, name: 'SGS' },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_SELLER },
        ],
      },
    ],
    ['an empty org', { org: '' }],
    ['an intake address that is not an email', { intakeAddress: 'intake' }],
    ['a date without time', { reportDueAt: '2026-12-15' }],
    ['a milestoneId that is not a UUID', { milestoneId: 'm-1' }],
    ['a missing milestoneId', { milestoneId: undefined }],
    ['a missing requestedAt', { requestedAt: undefined }],
    ['a missing reportDueAt', { reportDueAt: undefined }],
    ['a missing contractContext', { contractContext: undefined }],
    ['an open contractContext', context({ faultyRole: 'SELLER' })],
    [
      'a contractContext without contestedByRole',
      context({ contestedByRole: undefined }),
    ],
    ['another commodity', context({ commodity: 'COCOA' })],
    ['a lower-case issue type', context({ issueType: 'quality' })],
    [
      'an INSPECTOR as contestedByRole',
      context({ contestedByRole: 'INSPECTOR' }),
    ],
    ['an extra payload field', { cost: 'LOSER_PAYS' }],
  ])('rejects %s on both sides', (_case, patch) => {
    const message = sent(level2Envelope({ payload: level2Payload(patch) }));

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });

  it.each([
    ['another producer', { producer: 'contract-service' }],
    [
      'the Level 1.5 inspector eventType',
      { eventType: 'notification.level1_5_inspector_assignment_requested' },
    ],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects %s on both sides', (_case, overrides) => {
    const message = sent(level2Envelope(overrides));

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });

  /*
   * What the contract states only in words (the description of `recipients`)
   * or not at all (the due date after the request), the parser enforces: the
   * schema accepts these, and the parser dead-letters them on purpose.
   */
  it.each([
    [
      'two buyers and no seller',
      {
        recipients: [
          { ...LEVEL2_ORG_RECIPIENT },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_SELLER, role: 'BUYER' },
        ],
      },
    ],
    [
      'no organisation',
      {
        recipients: [
          { ...LEVEL2_BUYER, role: 'ARBITRATOR' },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_SELLER },
        ],
      },
    ],
    [
      'an organisation with a platform id',
      {
        recipients: [
          { ...LEVEL2_ORG_RECIPIENT, userId: LEVEL2_BUYER.userId },
          { ...LEVEL2_BUYER },
          { ...LEVEL2_SELLER },
        ],
      },
    ],
    [
      'a party without a platform id',
      {
        recipients: [
          { ...LEVEL2_ORG_RECIPIENT },
          { ...LEVEL2_BUYER, userId: null },
          { ...LEVEL2_SELLER },
        ],
      },
    ],
    [
      'a report due before the request',
      { reportDueAt: '2026-11-30T03:00:00Z' },
    ],
  ])(
    'the schema accepts %s, which its description rules out: the parser dead-letters it',
    (_case, patch) => {
      const message = sent(level2Envelope({ payload: level2Payload(patch) }));

      expect(contractAccepts(message)).toBe(true);
      expect(codeAccepts(message)).toBe(false);
    },
  );
});
