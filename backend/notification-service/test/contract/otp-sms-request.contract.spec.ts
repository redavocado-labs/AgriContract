/**
 * Contract test: parseOtpSmsRequest against OtpSmsRequest and the sendOtpSms
 * operation of contracts/openapi/golden-flow-api.yaml (D141), read from the
 * repository. If the contract changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { load } from 'js-yaml';
import {
  OTP_SMS_PURPOSES,
  OTP_SMS_REQUEST_FIELDS,
  OtpSmsRequestInvalidError,
  parseOtpSmsRequest,
} from '../../src/application/otp/otp-sms-request';
import { otpSmsRequest } from '../support/otp';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/openapi/golden-flow-api.yaml',
);

interface OpenApi {
  paths: Record<string, Record<string, Record<string, unknown>>>;
  components: {
    schemas: Record<
      string,
      {
        required: string[];
        properties: Record<string, Record<string, unknown>>;
        additionalProperties: boolean;
      }
    >;
  };
}

const api = load(readFileSync(CONTRACT, 'utf8')) as OpenApi;
const schema = api.components.schemas.OtpSmsRequest;
const operation = api.paths['/internal/v1/notifications/otp-sms'].post;

const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
const contractAccepts = ajv.compile(schema);

const codeAccepts = (body: unknown): boolean => {
  try {
    parseOtpSmsRequest(body);
    return true;
  } catch (err) {
    if (err instanceof OtpSmsRequestInvalidError) return false;
    throw err;
  }
};

/** JSON drops undefined, so a field set to undefined is a missing field. */
const body = (patch: Record<string, unknown>) =>
  JSON.parse(JSON.stringify({ ...otpSmsRequest(), ...patch })) as unknown;

describe('OtpSmsRequest contract (golden-flow-api.yaml)', () => {
  it('has the operation, path and service auth the controller implements', () => {
    expect(operation.operationId).toBe('sendOtpSms');
    expect(operation.security).toEqual([{ serviceAuth: [] }]);
    expect(Object.keys(operation.responses as object).sort()).toEqual([
      '200',
      '5XX',
    ]);
  });

  it('declares exactly the fields the code reads, all required, nothing more', () => {
    expect(Object.keys(schema.properties).sort()).toEqual(
      [...OTP_SMS_REQUEST_FIELDS].sort(),
    );
    expect([...schema.required].sort()).toEqual(
      [...OTP_SMS_REQUEST_FIELDS].sort(),
    );
    expect(schema.additionalProperties).toBe(false);
  });

  it('declares the purposes the code has a template for', () => {
    expect([...(schema.properties.purpose.enum as string[])].sort()).toEqual(
      [...OTP_SMS_PURPOSES].sort(),
    );
  });

  it.each<[string, Record<string, unknown>]>([
    ['a phone verification code', {}],
    ['a recovery code', { purpose: 'RECOVER_ACCOUNT' }],
    ['an 11-digit number', { recipientPhone: '84912345678' }],
    ['a 12-digit number', { recipientPhone: '841234567890' }],
    ['an expiry with an offset', { expiresAt: '2026-11-04T17:15:00+07:00' }],
  ])('accepts %s on both sides', (_case, patch) => {
    expect(contractAccepts(body(patch))).toBe(true);
    expect(codeAccepts(body(patch))).toBe(true);
  });

  it.each<[string, Record<string, unknown>]>([
    ['a number with +', { recipientPhone: '+84912345678' }],
    ['a national number', { recipientPhone: '0912345678' }],
    ['a number too short', { recipientPhone: '8491234567' }],
    ['a number too long', { recipientPhone: '8491234567890' }],
    ['a 5-digit code', { otpCode: '12345' }],
    ['a code with letters', { otpCode: '12345a' }],
    ['an unknown purpose', { purpose: 'VERIFY_EMAIL' }],
    ['a date without time', { expiresAt: '2026-11-04' }],
    ['an extra field', { recipientEmail: 'a@b.test' }],
    ...OTP_SMS_REQUEST_FIELDS.map(
      (field): [string, Record<string, unknown>] => [
        `a missing ${field}`,
        { [field]: undefined },
      ],
    ),
  ])('rejects %s on both sides', (_case, patch) => {
    expect(contractAccepts(body(patch))).toBe(false);
    expect(codeAccepts(body(patch))).toBe(false);
  });

  it('is stricter on requestId than the contract, as the OTP email is: it is stored in VARCHAR(36)', () => {
    const long = body({ requestId: 'r'.repeat(37) });

    expect(contractAccepts(long)).toBe(true);
    expect(codeAccepts(long)).toBe(false);
  });
});
