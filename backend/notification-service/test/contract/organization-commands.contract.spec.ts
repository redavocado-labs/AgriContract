/**
 * Contract test: parseOrganizationAuthorityNoticeRequested and
 * parseOrganizationInvitationRequested against
 * `organizationAuthorityNoticeRequested` and `organizationInvitationRequested`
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
  ORGANIZATION_AUTHORITY_NOTICE_FIELDS,
  ORGANIZATION_AUTHORITY_NOTICE_REQUESTED,
  ORGANIZATION_AUTHORITY_NOTICE_REQUIRED,
  ORGANIZATION_INVITATION_FIELDS,
  ORGANIZATION_INVITATION_REQUESTED,
  RECIPIENT_CONTACT_MIN_LENGTH,
  parseOrganizationAuthorityNoticeRequested,
  parseOrganizationInvitationRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  INVITATION_PERMISSIONS,
  ORGANIZATION_NOTICE_TYPES,
  ORGANIZATION_PERMISSIONS,
  ORGANIZATION_RECIPIENT_KINDS,
} from '../../src/application/commands';
import {
  orgInvitationEnvelope,
  orgInvitationPayload,
  orgNoticeEnvelope,
  orgNoticePayload,
} from '../support/commands';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/notification-commands.yaml',
);

interface Schema {
  $defs: Record<string, Record<string, unknown>>;
  oneOf: Array<{ $ref: string }>;
}

interface CommandProperties {
  eventType: { const: string };
  producer: { const: string };
  payload: {
    required: string[];
    additionalProperties: boolean;
    properties: Record<string, Record<string, unknown>>;
  };
}

const contract = load(readFileSync(CONTRACT, 'utf8')) as Schema;

/** The whole document, so $ref and $defs resolve; one Ajv each, as the $id repeats. */
const compile = (name: string) => {
  const ajv = new Ajv2020({ strict: false, allErrors: true });
  addFormats(ajv);
  return ajv.compile({
    ...contract,
    oneOf: undefined,
    allOf: [{ $ref: `#/$defs/${name}` }],
  });
};

const accepts =
  (parse: (body: Buffer) => unknown) =>
  (message: unknown): boolean => {
    try {
      parse(Buffer.from(JSON.stringify(message)));
      return true;
    } catch (err) {
      if (err instanceof NonRetryableError) return false;
      throw err;
    }
  };

/** The command's own properties, for the field-level assertions. */
const ownSchema = (name: string): CommandProperties => {
  const def = contract.$defs[name] as {
    allOf: Array<{ properties?: CommandProperties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) throw new Error(`${name} declares no payload`);
  return own.properties;
};

const enumOf = (property: Record<string, unknown>): string[] =>
  [
    ...((property.enum ??
      (property.items as { enum: string[] }).enum) as string[]),
  ].sort();

/** JSON drops undefined, so a field set to undefined is a missing field. */
const sent = (message: Record<string, unknown>): Record<string, unknown> =>
  JSON.parse(JSON.stringify(message)) as Record<string, unknown>;

const sorted = (values: readonly string[]) => [...values].sort();

type PayloadCase = [string, Record<string, unknown>];

describe('organizationAuthorityNoticeRequested contract (notification-commands.yaml)', () => {
  const name = 'organizationAuthorityNoticeRequested';
  const schema = ownSchema(name);
  const contractAccepts = compile(name);
  const codeAccepts = accepts(parseOrganizationAuthorityNoticeRequested);
  const message = (patch: Record<string, unknown>) =>
    sent(orgNoticeEnvelope({ payload: orgNoticePayload(patch) }));

  it('is a command of the contract, consumed by this service', () => {
    expect(contract.oneOf).toContainEqual({ $ref: `#/$defs/${name}` });
    expect(contract.$defs[name]['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType and producer the parser and the kinds use', () => {
    expect(schema.eventType.const).toBe(
      ORGANIZATION_AUTHORITY_NOTICE_REQUESTED,
    );
    expect(COMMAND_KINDS.organizationAuthorityGranted.eventType).toBe(
      schema.eventType.const,
    );
    expect(schema.producer.const).toBe('user-service');
  });

  it('declares exactly the payload fields the parser reads, and requires the same ones', () => {
    expect(sorted(Object.keys(schema.payload.properties))).toEqual(
      sorted(ORGANIZATION_AUTHORITY_NOTICE_FIELDS),
    );
    expect(sorted(schema.payload.required)).toEqual(
      sorted(ORGANIZATION_AUTHORITY_NOTICE_REQUIRED),
    );
    expect(schema.payload.additionalProperties).toBe(false);
    expect(schema.payload.properties.recipientContact.minLength).toBe(
      RECIPIENT_CONTACT_MIN_LENGTH,
    );
  });

  it('lists the notice types, recipient kinds and permissions the code has words for', () => {
    const p = schema.payload.properties;
    expect(enumOf(p.noticeType)).toEqual(sorted(ORGANIZATION_NOTICE_TYPES));
    expect(enumOf(p.recipientKind)).toEqual(
      sorted(ORGANIZATION_RECIPIENT_KINDS),
    );
    expect(enumOf(p.permissions)).toEqual(sorted(ORGANIZATION_PERMISSIONS));
  });

  it.each<PayloadCase>([
    ['a notice, as published', {}],
    ...ORGANIZATION_NOTICE_TYPES.map((noticeType): PayloadCase => [
      `the notice ${noticeType}`,
      { noticeType },
    ]),
    ...ORGANIZATION_RECIPIENT_KINDS.map((recipientKind): PayloadCase => [
      `the recipient kind ${recipientKind}`,
      { recipientKind },
    ]),
    [
      'only the required fields',
      {
        memberName: undefined,
        permissions: undefined,
        expiresAt: undefined,
        contractId: undefined,
        pendingSigningTasks: undefined,
        revokeLinkToken: undefined,
      },
    ],
    [
      'every optional field null',
      {
        memberName: null,
        expiresAt: null,
        contractId: null,
        pendingSigningTasks: null,
        revokeLinkToken: null,
      },
    ],
    ['no permission', { permissions: [] }],
    ['a permission twice', { permissions: ['SIGN', 'SIGN'] }],
    ['a contract', { contractId: '1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9' }],
    ['no signing task waiting', { pendingSigningTasks: 0 }],
    ['an empty organisation name', { organizationName: '' }],
    ['an instant with an offset', { expiresAt: '2027-12-03T00:00:00+07:00' }],
  ])('accepts %s on both sides', (_case, patch) => {
    expect(contractAccepts(message(patch))).toBe(true);
    expect(codeAccepts(message(patch))).toBe(true);
  });

  it.each<PayloadCase>([
    ['an unknown notice type', { noticeType: 'AUTHORITY_REVOKED' }],
    ['an unknown recipient kind', { recipientKind: 'OPERATOR' }],
    ['an unknown permission', { permissions: ['APPROVE'] }],
    ['permissions as null', { permissions: null }],
    ['a 4-character contact', { recipientContact: 'a@bc' }],
    ['a negative task count', { pendingSigningTasks: -1 }],
    ['a task count that is not an integer', { pendingSigningTasks: 1.5 }],
    ['a contract id that is not a UUID', { contractId: 'contract-1' }],
    ['an organisation id that is not a UUID', { organizationId: 'org-1' }],
    ['a date without time', { expiresAt: '2027-12-03' }],
    [
      'a user id in the payload',
      { userId: '1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f' },
    ],
    ...ORGANIZATION_AUTHORITY_NOTICE_REQUIRED.map((field): PayloadCase => [
      `a missing ${field}`,
      { [field]: undefined },
    ]),
  ])('rejects %s on both sides', (_case, patch) => {
    expect(contractAccepts(message(patch))).toBe(false);
    expect(codeAccepts(message(patch))).toBe(false);
  });

  /*
   * The one gap on purpose: the contract allows a phone number, which this
   * service cannot reach until the SMS port (#879). The command waits in the
   * DLQ to be replayed then, instead of being acked and lost.
   */
  it('refuses a phone number the contract allows: no SMS channel yet (#879)', () => {
    const phone = message({ recipientContact: '+84912345678' });

    expect(contractAccepts(phone)).toBe(true);
    expect(() =>
      parseOrganizationAuthorityNoticeRequested(
        Buffer.from(JSON.stringify(phone)),
      ),
    ).toThrow(/sends no SMS yet \(#879\)/);
  });

  it.each([
    ['another producer', { producer: 'contract-service' }],
    [
      'the invitation eventType',
      { eventType: ORGANIZATION_INVITATION_REQUESTED },
    ],
    ['a missing correlationId', { correlationId: undefined }],
  ])('rejects an envelope with %s on both sides', (_case, overrides) => {
    const msg = sent(orgNoticeEnvelope(overrides));

    expect(contractAccepts(msg)).toBe(false);
    expect(codeAccepts(msg)).toBe(false);
  });
});

describe('organizationInvitationRequested contract (notification-commands.yaml)', () => {
  const name = 'organizationInvitationRequested';
  const schema = ownSchema(name);
  const contractAccepts = compile(name);
  const codeAccepts = accepts(parseOrganizationInvitationRequested);
  const message = (patch: Record<string, unknown>) =>
    sent(orgInvitationEnvelope({ payload: orgInvitationPayload(patch) }));

  it('is a command of the contract, consumed by this service', () => {
    expect(contract.oneOf).toContainEqual({ $ref: `#/$defs/${name}` });
    expect(contract.$defs[name]['x-consumers']).toEqual([
      'notification-service',
    ]);
  });

  it('names the eventType and producer the parser and the kind use', () => {
    expect(schema.eventType.const).toBe(ORGANIZATION_INVITATION_REQUESTED);
    expect(COMMAND_KINDS.organizationInvitation.eventType).toBe(
      schema.eventType.const,
    );
    expect(schema.producer.const).toBe('user-service');
  });

  it('declares exactly the payload fields the parser reads, all required', () => {
    expect(sorted(Object.keys(schema.payload.properties))).toEqual(
      sorted(ORGANIZATION_INVITATION_FIELDS),
    );
    expect(sorted(schema.payload.required)).toEqual(
      sorted(ORGANIZATION_INVITATION_FIELDS),
    );
    expect(schema.payload.additionalProperties).toBe(false);
    expect(enumOf(schema.payload.properties.permissions)).toEqual(
      sorted(INVITATION_PERMISSIONS),
    );
  });

  it.each<PayloadCase>([
    ['an invitation, as published', {}],
    ['both permissions', { permissions: ['TRADE', 'ADMINISTER'] }],
    ['no permission', { permissions: [] }],
    ['an instant with an offset', { expiresAt: '2026-12-10T09:00:00+07:00' }],
  ])('accepts %s on both sides', (_case, patch) => {
    expect(contractAccepts(message(patch))).toBe(true);
    expect(codeAccepts(message(patch))).toBe(true);
  });

  it.each<PayloadCase>([
    [
      'the SIGN permission, which an invitation never grants',
      { permissions: ['SIGN'] },
    ],
    ['an address that is not one', { recipientEmail: 'lan.htx.test' }],
    ['an invitation id that is not a UUID', { invitationId: 'inv-1' }],
    ['a date without time', { expiresAt: '2026-12-10' }],
    ['a null expiry', { expiresAt: null }],
    ...ORGANIZATION_INVITATION_FIELDS.map((field): PayloadCase => [
      `a missing ${field}`,
      { [field]: undefined },
    ]),
  ])('rejects %s on both sides', (_case, patch) => {
    expect(contractAccepts(message(patch))).toBe(false);
    expect(codeAccepts(message(patch))).toBe(false);
  });
});
