import { AsyncLocalStorage } from 'node:async_hooks';
import { randomUUID } from 'node:crypto';
import type { IncomingMessage } from 'node:http';
import { UUID_PATTERN } from './envelope.js';

/**
 * The id of the request or message being handled (D185), same rules as the Java `CorrelationIds`. It is for
 * finding log lines only: a client may send its own, so it is never evidence and never a deduplication key.
 */
const storage = new AsyncLocalStorage<string | undefined>();

const HEADER = 'x-correlation-id';

const isUuid = (value: unknown): value is string => typeof value === 'string' && UUID_PATTERN.test(value);

/** Undefined outside a request or message, e.g. in a scheduled job. */
export function currentCorrelationId(): string | undefined {
  return storage.getStore();
}

/** Only a UUID may reach the logs: with anything else `work` runs without an id, not with an older one. */
export function runWithCorrelationId<T>(id: unknown, work: () => T): T {
  return storage.run(isUuid(id) ? id : undefined, work);
}

/** X-Correlation-Id if it is a UUID, else a new id, kept in the header so that every later read gives the same one. */
export function requestCorrelationId(req: Pick<IncomingMessage, 'headers'>): string {
  const sent = req.headers[HEADER];
  const id = isUuid(sent) ? sent : randomUUID();
  req.headers[HEADER] = id;
  return id;
}

/** Express middleware; register it first, so a 401 or a malformed body is logged with the id too. */
export function correlationMiddleware(req: Pick<IncomingMessage, 'headers'>, _res: unknown, next: () => void): void {
  runWithCorrelationId(requestCorrelationId(req), () => next());
}

/** Header of a call to another AgriContract service. Never send it to an outside one. */
export function correlationHeaders(): Record<string, string> {
  const id = currentCorrelationId();
  return id ? { 'X-Correlation-Id': id } : {};
}

/** The envelope's correlationId, or its eventId when that is missing or not a UUID (D61). */
export function messageCorrelationId(body: Buffer): string | undefined {
  try {
    const envelope = JSON.parse(body.toString('utf8')) as { correlationId?: unknown; eventId?: unknown } | null;
    return [envelope?.correlationId, envelope?.eventId].find(isUuid);
  } catch {
    return undefined; // the consumer itself rejects an unreadable body
  }
}
