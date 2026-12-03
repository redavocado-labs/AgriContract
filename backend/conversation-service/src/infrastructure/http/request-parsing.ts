import type { MessageRange } from '../../application/ports';
import { isUuid } from '../../application/conversation.use-cases';
import { ValidationError } from '../../application/errors';

type Query = Record<string, unknown>;

const single = (value: unknown): unknown =>
  Array.isArray(value) ? (value as unknown[])[0] : value;

export function uuidParam(value: unknown, name: string): string {
  const v = single(value);
  if (!isUuid(v)) throw new ValidationError([`${name} must be a UUID`]);
  return v.toLowerCase();
}

export function optionalUuid(query: Query, name: string): string | null {
  const v = single(query[name]);
  return v === undefined || v === '' ? null : uuidParam(v, name);
}

export function integerParam(
  query: Query,
  name: string,
  min: number,
  max: number,
  fallback: number | null,
): number | null {
  const v = single(query[name]);
  if (v === undefined || v === '') return fallback;
  const n = typeof v === 'string' && /^-?\d+$/.test(v) ? Number(v) : NaN;
  if (!Number.isSafeInteger(n) || n < min || n > max) {
    throw new ValidationError([
      `${name} must be an integer from ${min} to ${max}`,
    ]);
  }
  return n;
}

const MAX_SEQUENCE = 2_147_483_647;

/** afterSequence / beforeSequence / limit of the message lists. */
export function rangeOf(query: Query): MessageRange {
  return {
    afterSequence: integerParam(query, 'afterSequence', 0, MAX_SEQUENCE, null),
    beforeSequence: integerParam(
      query,
      'beforeSequence',
      1,
      MAX_SEQUENCE,
      null,
    ),
    limit: integerParam(query, 'limit', 1, 200, 50) ?? 50,
  };
}

/** Every write requires Idempotency-Key (format uuid). */
export function idempotencyKey(header: unknown): string {
  return uuidParam(header, 'Idempotency-Key');
}

/** A JSON object with exactly the allowed fields. */
export function strictObject(
  body: unknown,
  allowed: readonly string[],
  required: readonly string[],
): Record<string, unknown> {
  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    throw new ValidationError(['body must be a JSON object']);
  }
  const value = body as Record<string, unknown>;
  const problems = [
    ...Object.keys(value)
      .filter((key) => !allowed.includes(key))
      .map((key) => `unknown field "${key}"`),
    ...required
      .filter((key) => value[key] === undefined)
      .map((key) => `field "${key}" is required`),
  ];
  if (problems.length > 0) throw new ValidationError(problems);
  return value;
}
