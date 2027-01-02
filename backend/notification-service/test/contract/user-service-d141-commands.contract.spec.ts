/**
 * Contract test: the parsers of user-service's D141 and D184 commands against
 * `staffAccountChangedRequested`, `inspectorLicenceReminderRequested`,
 * `accountRecoveryNoticeRequested` and `accountRecoveryResultRequested` of
 * contracts/events/notification-commands.yaml, read from the repository. If the contract changes, this fails until the
 * code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { NonRetryableError } from '@agricontract/eventing';
import { load } from 'js-yaml';
import {
  ACCOUNT_RECOVERY_NOTICE_FIELDS,
  ACCOUNT_RECOVERY_NOTICE_REQUESTED,
  ACCOUNT_RECOVERY_NOTICE_REQUIRED,
  ACCOUNT_RECOVERY_RESULT_FIELDS,
  ACCOUNT_RECOVERY_RESULT_REQUESTED,
  INSPECTOR_LICENCE_REMINDER_FIELDS,
  INSPECTOR_LICENCE_REMINDER_REQUESTED,
  STAFF_ACCOUNT_CHANGED_FIELDS,
  STAFF_ACCOUNT_CHANGED_REQUESTED,
  parseAccountRecoveryNoticeRequested,
  parseAccountRecoveryResultRequested,
  parseInspectorLicenceReminderRequested,
  parseStaffAccountChangedRequested,
} from '../../src/infrastructure/messaging/notification-command.parsers';
import { COMMAND_KINDS } from '../../src/application/notification-command-kinds';
import {
  LICENCE_REMINDER_STAGES,
  RECOVERY_RESULTS,
  RECOVERY_STAGES,
  STAFF_ACTIONS,
  STAFF_REASON_MAX_LENGTH,
  STAFF_ROLES,
} from '../../src/application/commands';
import {
  licenceEnvelope,
  licencePayload,
  recoveryEnvelope,
  recoveryPayload,
  recoveryResultEnvelope,
  recoveryResultPayload,
  staffEnvelope,
  staffPayload,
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

const ownSchema = (name: string): CommandProperties => {
  const def = contract.$defs[name] as {
    allOf: Array<{ properties?: CommandProperties }>;
  };
  const own = def.allOf.find((part) => part.properties?.payload);
  if (!own?.properties) throw new Error(`${name} declares no payload`);
  return own.properties;
};

const sent = (message: Record<string, unknown>): Record<string, unknown> =>
  JSON.parse(JSON.stringify(message)) as Record<string, unknown>;

const sorted = (values: readonly string[]) => [...values].sort();

type PayloadCase = [string, Record<string, unknown>];

interface Case {
  name: string;
  eventType: string;
  kind: { eventType: string };
  parse: (body: Buffer) => unknown;
  fields: readonly string[];
  required: readonly string[];
  envelope: (o?: Record<string, unknown>) => Record<string, unknown>;
  payload: (o?: Record<string, unknown>) => Record<string, unknown>;
  enums: Record<string, readonly string[]>;
  valid: PayloadCase[];
  invalid: PayloadCase[];
}

const RECIPIENT = {
  userId: '9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d',
  email: 'a@x.test',
};

const CASES: Case[] = [
  {
    name: 'staffAccountChangedRequested',
    eventType: STAFF_ACCOUNT_CHANGED_REQUESTED,
    kind: COMMAND_KINDS.staffAccountChanged,
    parse: parseStaffAccountChangedRequested,
    fields: STAFF_ACCOUNT_CHANGED_FIELDS,
    required: STAFF_ACCOUNT_CHANGED_FIELDS,
    envelope: staffEnvelope,
    payload: staffPayload,
    enums: { role: STAFF_ROLES, action: STAFF_ACTIONS },
    valid: [
      ...STAFF_ACTIONS.map((action): PayloadCase => [
        `action ${action}`,
        { action },
      ]),
      ...STAFF_ROLES.map((role): PayloadCase => [`role ${role}`, { role }]),
      ['no reason', { reason: null }],
      ['an empty reason', { reason: '' }],
      [
        'a 1000-character reason',
        { reason: 'r'.repeat(STAFF_REASON_MAX_LENGTH) },
      ],
      [
        'two ADMINs',
        {
          recipients: [
            { ...RECIPIENT, role: 'ADMIN' },
            { ...RECIPIENT, email: 'b@x.test', role: 'ADMIN' },
          ],
        },
      ],
    ],
    invalid: [
      [
        'a 1001-character reason',
        { reason: 'r'.repeat(STAFF_REASON_MAX_LENGTH + 1) },
      ],
      ['a BUYER role', { role: 'BUYER' }],
      ['a DELETED action', { action: 'DELETED' }],
      ['an actor that is not a UUID', { actorUserId: 'admin-1' }],
      ['no recipient', { recipients: [] }],
      ['a date without time', { occurredAt: '2026-12-03' }],
    ],
  },
  {
    name: 'inspectorLicenceReminderRequested',
    eventType: INSPECTOR_LICENCE_REMINDER_REQUESTED,
    kind: COMMAND_KINDS.inspectorLicenceReminder,
    parse: parseInspectorLicenceReminderRequested,
    fields: INSPECTOR_LICENCE_REMINDER_FIELDS,
    required: INSPECTOR_LICENCE_REMINDER_FIELDS,
    envelope: licenceEnvelope,
    payload: licencePayload,
    enums: { stage: LICENCE_REMINDER_STAGES },
    valid: [
      ['the 2-day stage', { stage: 'DAYS_2' }],
      ['an expiry with an offset', { expiresAt: '2026-12-11T00:00:00+07:00' }],
    ],
    invalid: [
      ['a 1-day stage', { stage: 'DAYS_1' }],
      ['an inspector that is not a UUID', { inspectorUserId: 'insp-1' }],
      ['a null expiry', { expiresAt: null }],
    ],
  },
  {
    name: 'accountRecoveryNoticeRequested',
    eventType: ACCOUNT_RECOVERY_NOTICE_REQUESTED,
    kind: COMMAND_KINDS.accountRecoveryNotice,
    parse: parseAccountRecoveryNoticeRequested,
    fields: ACCOUNT_RECOVERY_NOTICE_FIELDS,
    required: ACCOUNT_RECOVERY_NOTICE_REQUIRED,
    envelope: recoveryEnvelope,
    payload: recoveryPayload,
    enums: { stage: RECOVERY_STAGES },
    valid: [
      ...RECOVERY_STAGES.map((stage): PayloadCase => [
        `stage ${stage}`,
        { stage },
      ]),
      [
        'only the required fields',
        {
          requestId: undefined,
          waitUntil: undefined,
          objectionLinkToken: undefined,
        },
      ],
      [
        'the optional fields null',
        { requestId: null, waitUntil: null, objectionLinkToken: null },
      ],
    ],
    invalid: [
      ['an unknown stage', { stage: 'EXPIRED' }],
      ['a request id that is not a UUID', { requestId: 'req-1' }],
      ['a date without time', { waitUntil: '2026-12-07' }],
      ['a token that is not a string', { objectionLinkToken: 12 }],
    ],
  },
  {
    name: 'accountRecoveryResultRequested',
    eventType: ACCOUNT_RECOVERY_RESULT_REQUESTED,
    kind: COMMAND_KINDS.accountRecoveryResult,
    parse: parseAccountRecoveryResultRequested,
    fields: ACCOUNT_RECOVERY_RESULT_FIELDS,
    required: ACCOUNT_RECOVERY_RESULT_FIELDS,
    envelope: recoveryResultEnvelope,
    payload: recoveryResultPayload,
    enums: { result: RECOVERY_RESULTS },
    valid: [['a rejected request', { result: 'REJECTED' }]],
    invalid: [
      ['an unknown result', { result: 'RECOVERED_BY_PHONE' }],
      ['a request id that is not a UUID', { requestId: 'req-1' }],
      ['a null request id', { requestId: null }],
      ['an address that is not an email', { recipientEmail: '+84912345678' }],
      ['a reason', { reason: 'CONTACT_TAKEN' }],
      ['the account', { userId: RECIPIENT.userId }],
    ],
  },
];

describe.each(CASES)('$name contract (notification-commands.yaml)', (c) => {
  const schema = ownSchema(c.name);
  const contractAccepts = compile(c.name);
  const codeAccepts = accepts(c.parse);
  const message = (patch: Record<string, unknown>) =>
    sent(c.envelope({ payload: c.payload(patch) }));

  it('is a command of the contract, from user-service to this service', () => {
    expect(contract.oneOf).toContainEqual({ $ref: `#/$defs/${c.name}` });
    expect(contract.$defs[c.name]['x-consumers']).toEqual([
      'notification-service',
    ]);
    expect(schema.eventType.const).toBe(c.eventType);
    expect(c.kind.eventType).toBe(c.eventType);
    expect(schema.producer.const).toBe('user-service');
  });

  it('declares exactly the payload fields the parser reads, and requires the same ones', () => {
    expect(sorted(Object.keys(schema.payload.properties))).toEqual(
      sorted(c.fields),
    );
    expect(sorted(schema.payload.required)).toEqual(sorted(c.required));
    expect(schema.payload.additionalProperties).toBe(false);
    for (const [field, values] of Object.entries(c.enums)) {
      expect(sorted(schema.payload.properties[field].enum as string[])).toEqual(
        sorted(values),
      );
    }
  });

  it.each<PayloadCase>([['the fixture, as published', {}], ...c.valid])(
    'accepts %s on both sides',
    (_case, patch) => {
      expect(contractAccepts(message(patch))).toBe(true);
      expect(codeAccepts(message(patch))).toBe(true);
    },
  );

  it.each<PayloadCase>([
    ...c.invalid,
    ['an unknown field', { contactEmail: 'a@x.test' }],
    ...c.required.map((field): PayloadCase => [
      `a missing ${field}`,
      { [field]: undefined },
    ]),
  ])('rejects %s on both sides', (_case, patch) => {
    expect(contractAccepts(message(patch))).toBe(false);
    expect(codeAccepts(message(patch))).toBe(false);
  });

  it('rejects another producer on both sides', () => {
    const msg = sent(c.envelope({ producer: 'contract-service' }));

    expect(contractAccepts(msg)).toBe(false);
    expect(codeAccepts(msg)).toBe(false);
  });
});
