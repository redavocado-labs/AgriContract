/**
 * Contract test: parseListingModerationRequested against
 * `listingModerationRequested` of contracts/events/notification-commands.yaml,
 * read from the repository. If the contract changes, this fails until the
 * code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  LISTING_MODERATION_FIELDS,
  LISTING_MODERATION_REQUESTED,
  parseListingModerationRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  LISTING_MODERATION_ACTIONS,
  LISTING_MODERATION_REASON_MAX_LENGTH,
} from '../../src/application/commands';
import {
  listingModerationEnvelope,
  listingModerationPayload,
} from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

interface Schema {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
}

interface ListingModerationProperties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    additionalProperties: boolean;
    properties: Record<string, unknown> & {
      action: { enum: string[] };
      reason: { type: string; minLength: number; maxLength: number };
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
  allOf: [{ $ref: '#/$defs/listingModerationRequested' }],
});

const codeAccepts = (message: unknown): boolean => {
  try {
    parseListingModerationRequested(Buffer.from(JSON.stringify(message)));
    return true;
  } catch (err) {
    if (err instanceof NonRetryableError) return false;
    throw err;
  }
};

/** The command's own properties, for the field-level assertions. */
const listingModerationSchema = (): ListingModerationProperties => {
  const def = contract.$defs.listingModerationRequested as {
    allOf: Array<{ properties?: ListingModerationProperties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) {
    throw new Error('listingModerationRequested declares no payload');
  }
  return own.properties;
};

/** JSON drops undefined, so a field set to undefined is a missing field. */
const sent = (message: Record<string, unknown>): Record<string, unknown> =>
  JSON.parse(JSON.stringify(message)) as Record<string, unknown>;

const sorted = (values: readonly string[]) => [...values].sort();

/** A case name and the payload fields it changes. */
type PayloadCase = [string, Record<string, unknown>];

describe('listingModerationRequested contract (notification-commands.yaml)', () => {
  const schema = listingModerationSchema();

  it('is a command of the contract, consumed by this service', () => {
    expect(contract.oneOf).toContainEqual({
      $ref: '#/$defs/listingModerationRequested',
    });
    expect(contract.$defs.listingModerationRequested['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType, producer and dedup type the parser and the kind use', () => {
    expect(schema.eventType.const).toBe(LISTING_MODERATION_REQUESTED);
    expect(COMMAND_KINDS.listingModeration.eventType).toBe(
      schema.eventType.const,
    );
    expect(schema.producer.const).toBe('product-service');
    expect(
      contract.$defs.listingModerationRequested['x-deduplication-key'],
    ).toBe(
      `eventId + recipientEmail + ${COMMAND_KINDS.listingModeration.notificationType}`,
    );
  });

  it('declares exactly the payload fields the parser reads, all required, nothing more', () => {
    expect(sorted(Object.keys(schema.payload.properties))).toEqual(
      sorted(LISTING_MODERATION_FIELDS),
    );
    expect(sorted(schema.payload.required)).toEqual(
      sorted(LISTING_MODERATION_FIELDS),
    );
    expect(schema.payload.additionalProperties).toBe(false);
  });

  it('lists the actions and bounds the reason as the parser does', () => {
    expect(sorted(schema.payload.properties.action.enum)).toEqual(
      sorted(LISTING_MODERATION_ACTIONS),
    );
    expect(schema.payload.properties.reason).toMatchObject({
      type: 'string',
      minLength: 1,
      maxLength: LISTING_MODERATION_REASON_MAX_LENGTH,
    });
  });

  it.each<PayloadCase>([
    ['a suspension, as published', {}],
    ['an unsuspension, with its reason', { action: 'UNSUSPENDED' }],
    ['a one-character reason', { reason: 'x' }],
    ['a 500-character reason', { reason: 'r'.repeat(500) }],
    // Both count code points: 500 of these are 1000 UTF-16 units.
    ['500 characters outside the BMP', { reason: '\u{1F33F}'.repeat(500) }],
    ['a reason with markup', { reason: '<b>x</b> & <script>' }],
    ['a one-character product name', { productName: 'A' }],
    ['an instant with an offset', { occurredAt: '2026-12-20T09:30:00+07:00' }],
  ])('accepts %s on both sides', (_case, patch) => {
    const message = sent(
      listingModerationEnvelope({ payload: listingModerationPayload(patch) }),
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
    ['an unknown action', { action: 'DELETED' }],
    ['an action in the wrong case', { action: 'suspended' }],
    ['an empty reason', { reason: '' }],
    [
      'a null reason on an unsuspension',
      { action: 'UNSUSPENDED', reason: null },
    ],
    ['a 501-character reason', { reason: 'r'.repeat(501) }],
    ['501 characters outside the BMP', { reason: '\u{1F33F}'.repeat(501) }],
    ['an empty product name', { productName: '' }],
    ['an address that is not one', { recipientEmail: 'seller.listing.test' }],
    ['a seller id that is not a UUID', { userId: 'seller-1' }],
    ['a listing id that is not a UUID', { listingId: 'listing-1' }],
    ['a date without time', { occurredAt: '2026-12-20' }],
    ['recipients in the payload', { recipients: [] }],
    ...LISTING_MODERATION_FIELDS.map((field): PayloadCase => [
      `a missing ${field}`,
      { [field]: undefined },
    ]),
  ])('rejects %s on both sides', (_case, patch) => {
    const message = sent(
      listingModerationEnvelope({ payload: listingModerationPayload(patch) }),
    );

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });

  it.each([
    ['another producer', { producer: 'user-service' }],
    [
      'the plot evidence eventType',
      { eventType: 'notification.plot_evidence_requested' },
    ],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects an envelope with %s on both sides', (_case, overrides) => {
    const message = sent(listingModerationEnvelope(overrides));

    expect(contractAccepts(message)).toBe(false);
    expect(codeAccepts(message)).toBe(false);
  });
});
