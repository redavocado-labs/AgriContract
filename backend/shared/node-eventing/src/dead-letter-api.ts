import { createHash, timingSafeEqual } from 'node:crypto';
import type { IncomingMessage } from 'node:http';
import {
  DEAD_LETTER_STATUSES,
  DeadLetterError,
  type DeadLetterCommand,
  type DeadLetterPage,
  type DeadLetterStatus,
  type DeadLetterView,
  type DeadLetters,
} from './dead-letter.js';
import { UUID_PATTERN, isPlainObject } from './envelope.js';

/** An Express request; `body` is set when the app has a JSON body parser. */
export type DeadLetterRequest = IncomingMessage & { query?: unknown; body?: unknown };

type Role = 'OPERATOR' | 'ADMIN';

const MAX_BODY_BYTES = 16 * 1024;
const REASON_MIN = 10;
const REASON_MAX = 500;

/**
 * The four operations under /api/v1/admin/dlq/{service} (supplementary-services-api.yaml), without a framework: each
 * service's controller only names the routes and turns DeadLetterError into its error envelope. The caller comes from
 * the API gateway's headers and is checked before the body is read. An empty gateway secret refuses everyone.
 */
export class DeadLetterApi {
  constructor(
    private readonly letters: Pick<DeadLetters<unknown>, 'page' | 'replay' | 'decide' | 'park'>,
    private readonly gatewaySecret: string,
  ) {}

  /** listDeadLetters */
  async list(req: DeadLetterRequest): Promise<DeadLetterPage> {
    this.caller(req, 'OPERATOR', 'ADMIN');
    const query = (req.query ?? {}) as Record<string, unknown>;
    const status = query.status ?? null;
    if (status !== null && !(DEAD_LETTER_STATUSES as readonly unknown[]).includes(status)) {
      throw invalid(`status must be one of ${DEAD_LETTER_STATUSES.join(', ')}`);
    }
    const queue = query.queue ?? null;
    if (queue !== null && (typeof queue !== 'string' || queue.length > 200)) {
      throw invalid('queue must be one name of at most 200 characters');
    }
    return this.letters.page(
      { status: status as DeadLetterStatus | null, queue },
      integer(query.page, 'page', 0, 1_000_000, 0),
      integer(query.size, 'size', 1, 100, 20),
    );
  }

  /** replayDeadLetter */
  async replay(req: DeadLetterRequest, deadLetterId: string): Promise<DeadLetterView> {
    const { command } = await this.command(req, deadLetterId, 'OPERATOR', ['reason']);
    return this.letters.replay(command);
  }

  /** decideDeadLetterReplay */
  async decide(req: DeadLetterRequest, deadLetterId: string): Promise<DeadLetterView> {
    const { command, body } = await this.command(req, deadLetterId, 'ADMIN', ['approve', 'reason']);
    if (typeof body.approve !== 'boolean') throw invalid('field "approve" must be true or false');
    return this.letters.decide(command, body.approve);
  }

  /** parkDeadLetter */
  async park(req: DeadLetterRequest, deadLetterId: string): Promise<DeadLetterView> {
    const { command } = await this.command(req, deadLetterId, 'OPERATOR', ['reason']);
    return this.letters.park(command);
  }

  private async command(
    req: DeadLetterRequest,
    deadLetterId: string,
    role: Role,
    fields: readonly string[],
  ): Promise<{ command: DeadLetterCommand; body: Record<string, unknown> }> {
    const { actorId, actorRole } = this.caller(req, role);
    const id = uuid(deadLetterId, 'deadLetterId');
    const idempotencyKey = uuid(req.headers['idempotency-key'], 'Idempotency-Key');
    const body = await readJson(req);
    if (!isPlainObject(body)) throw invalid('body must be a JSON object');
    const unknown = Object.keys(body).filter((name) => !fields.includes(name));
    if (unknown.length > 0) throw invalid(`body may only have ${fields.join(' and ')}`);
    const reason = typeof body.reason === 'string' ? body.reason.trim() : '';
    const length = [...reason].length;
    if (length < REASON_MIN || length > REASON_MAX) {
      throw invalid(`field "reason" must be ${REASON_MIN} to ${REASON_MAX} characters`);
    }
    return { command: { deadLetterId: id, actorId, actorRole, idempotencyKey, reason }, body };
  }

  private caller(req: DeadLetterRequest, ...allowed: Role[]): { actorId: string; actorRole: Role } {
    const secret = req.headers['x-gateway-secret'];
    const userId = req.headers['x-user-id'];
    if (
      !this.gatewaySecret ||
      typeof secret !== 'string' ||
      !timingSafeEqual(digest(secret), digest(this.gatewaySecret)) ||
      typeof userId !== 'string' ||
      !UUID_PATTERN.test(userId.trim())
    ) {
      throw new DeadLetterError(401, 'UNAUTHORIZED', 'Unauthorized');
    }
    const roles = String(req.headers['x-user-role'] ?? '')
      .split(',')
      .map((role) => role.trim().toUpperCase());
    const actorRole = allowed.find((role) => roles.includes(role));
    if (!actorRole) throw new DeadLetterError(403, 'ROLE_FORBIDDEN', `Needs the role ${allowed.join(' or ')}`);
    return { actorId: userId.trim().toLowerCase(), actorRole };
  }
}

const invalid = (message: string) => new DeadLetterError(400, 'VALIDATION_ERROR', message);

const digest = (value: string): Buffer => createHash('sha256').update(value, 'utf8').digest();

function uuid(value: unknown, name: string): string {
  if (typeof value !== 'string' || !UUID_PATTERN.test(value)) throw invalid(`${name} must be a UUID`);
  return value.toLowerCase();
}

function integer(value: unknown, name: string, min: number, max: number, fallback: number): number {
  if (value === undefined) return fallback;
  const n = typeof value === 'string' && /^\d{1,9}$/.test(value) ? Number(value) : NaN;
  if (!(n >= min && n <= max)) throw invalid(`${name} must be an integer from ${min} to ${max}`);
  return n;
}

/** The parsed body of an app with a body parser, else reads the stream. No message quotes the body. */
async function readJson(req: DeadLetterRequest): Promise<unknown> {
  if (req.body !== undefined || req.readableEnded) return req.body;
  const chunks: Buffer[] = [];
  let size = 0;
  try {
    for await (const chunk of req as AsyncIterable<Buffer>) {
      size += chunk.length;
      if (size <= MAX_BODY_BYTES) chunks.push(chunk); // over the limit: read to the end so that the answer gets out
    }
  } catch {
    throw invalid('body could not be read');
  }
  if (size > MAX_BODY_BYTES) throw invalid(`body is larger than ${MAX_BODY_BYTES} bytes`);
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    throw invalid('body is not valid JSON');
  }
}
