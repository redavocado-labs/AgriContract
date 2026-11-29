/**
 * Contract test: parsePlotEvidenceRequested against `plotEvidenceRequested`
 * of contracts/events/notification-commands.yaml, read from the repository.
 * If the contract changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  PLOT_EVIDENCE_FIELDS,
  PLOT_EVIDENCE_REQUESTED,
  parsePlotEvidenceRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  PLOT_EVIDENCE_NOTE_MAX_LENGTH,
  PLOT_EVIDENCE_REASONS,
} from '../../src/application/commands';
import { plotEvidenceEnvelope, plotEvidencePayload } from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

interface Schema {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
}

interface PlotEvidenceProperties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    additionalProperties: boolean;
    properties: Record<string, unknown> & {
      reasons: { type: string; minItems: number; items: { enum: string[] } };
      operatorNote: { type: string; minLength: number; maxLength: number };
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
  allOf: [{ $ref: '#/$defs/plotEvidenceRequested' }],
});

const codeAccepts = (message: unknown): boolean => {
  try {
    parsePlotEvidenceRequested(Buffer.from(JSON.stringify(message)));
    return true;
  } catch (err) {
    if (err instanceof NonRetryableError) return false;
    throw err;
  }
};

/** The command's own properties, for the field-level assertions. */
const plotEvidenceSchema = (): PlotEvidenceProperties => {
  const def = contract.$defs.plotEvidenceRequested as {
    allOf: Array<{ properties?: PlotEvidenceProperties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) {
    throw new Error('plotEvidenceRequested declares no payload');
  }
  return own.properties;
};

/** JSON drops undefined, so a field set to undefined is a missing field. */
const sent = (message: Record<string, unknown>): Record<string, unknown> =>
  JSON.parse(JSON.stringify(message)) as Record<string, unknown>;

const sorted = (values: readonly string[]) => [...values].sort();

/** A case name and the payload fields it changes. */
type PayloadCase = [string, Record<string, unknown>];

describe('plotEvidenceRequested contract (notification-commands.yaml)', () => {
  const schema = plotEvidenceSchema();

  it('is a command of the contract, consumed by this service', () => {
    expect(contract.oneOf).toContainEqual({
      $ref: '#/$defs/plotEvidenceRequested',
    });
    expect(contract.$defs.plotEvidenceRequested['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType and producer the parser and the kind use', () => {
    expect(schema.eventType.const).toBe(PLOT_EVIDENCE_REQUESTED);
    expect(COMMAND_KINDS.plotEvidenceRequested.eventType).toBe(
      schema.eventType.const,
    );
    expect(schema.producer.const).toBe('product-service');
  });

  it('declares exactly the payload fields the parser reads, all required, nothing more', () => {
    expect(sorted(Object.keys(schema.payload.properties))).toEqual(
      sorted(PLOT_EVIDENCE_FIELDS),
    );
    expect(sorted(schema.payload.required)).toEqual(
      sorted(PLOT_EVIDENCE_FIELDS),
    );
    expect(schema.payload.additionalProperties).toBe(false);
  });

  it('lists the reasons and bounds the note as the parser does', () => {
    expect(schema.payload.properties.reasons.minItems).toBe(1);
    expect(sorted(schema.payload.properties.reasons.items.enum)).toEqual(
      sorted(PLOT_EVIDENCE_REASONS),
    );
    expect(schema.payload.properties.operatorNote).toEqual({
      type: 'string',
      minLength: 1,
      maxLength: PLOT_EVIDENCE_NOTE_MAX_LENGTH,
    });
  });

  it.each<PayloadCase>([
    ['a request, as published', {}],
    ...PLOT_EVIDENCE_REASONS.map((reason): PayloadCase => [
      `the reason ${reason} alone`,
      { reasons: [reason] },
    ]),
    ['every reason', { reasons: [...PLOT_EVIDENCE_REASONS] }],
    [
      'PROVINCE_MISMATCH with another reason',
      { reasons: ['FOREST_RISK', 'PROVINCE_MISMATCH'] },
    ],
    ['a reason twice', { reasons: ['OVERLAP', 'OVERLAP'] }],
    ['a one-character note', { operatorNote: 'x' }],
    ['a 1000-character note', { operatorNote: 'n'.repeat(1000) }],
    // Both count code points: 1000 of these are 2000 UTF-16 units.
    [
      '1000 characters outside the BMP',
      { operatorNote: '\u{1F33F}'.repeat(1000) },
    ],
    ['a one-character label', { householdLabel: 'A' }],
    ['an instant with an offset', { requestedAt: '2026-11-29T10:00:00+07:00' }],
  ])('accepts %s on both sides', (_case, patch) => {
    const message = sent(
      plotEvidenceEnvelope({ payload: plotEvidencePayload(patch) }),
    );

    expect(contractAccepts(message)).toBe(true);
    expect(codeAccepts(message)).toBe(true);
  });

  /*
   * Both directions: a message the contract accepts but the parser rejects
   * would dead-letter a valid command; one the parser accepts but the
   * contract rejects would send an email no publisher promised.
   */
  it.each<PayloadCase>([
    ['no reason', { reasons: [] }],
    ['an unknown reason', { reasons: ['YIELD_ANOMALY'] }],
    ['a reason in the wrong case', { reasons: ['province_mismatch'] }],
    ['reasons as a string', { reasons: 'OVERLAP' }],
    ['an empty note', { operatorNote: '' }],
    ['a 1001-character note', { operatorNote: 'n'.repeat(1001) }],
    [
      '1001 characters outside the BMP',
      { operatorNote: '\u{1F33F}'.repeat(1001) },
    ],
    ['a null note', { operatorNote: null }],
    ['an empty label', { householdLabel: '' }],
    ['an address that is not one', { recipientEmail: 'seller.plot.test' }],
    ['a seller id that is not a UUID', { userId: 'seller-1' }],
    ['a plot id that is not a UUID', { registryEntryId: 'plot-1' }],
    ['a date without time', { requestedAt: '2026-11-29' }],
    ['recipients in the payload', { recipients: [] }],
    ...PLOT_EVIDENCE_FIELDS.map((field): PayloadCase => [
      `a missing ${field}`,
      { [field]: undefined },
    ]),
  ])('rejects %s on both sides', (_case, patch) => {
    const message = sent(
      plotEvidenceEnvelope({ payload: plotEvidencePayload(patch) }),
    );

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });

  it.each([
    ['another producer', { producer: 'user-service' }],
    [
      'the KYC-result eventType',
      { eventType: 'notification.user_kyc_result_requested' },
    ],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects an envelope with %s on both sides', (_case, overrides) => {
    const message = sent(plotEvidenceEnvelope(overrides));

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });
});
