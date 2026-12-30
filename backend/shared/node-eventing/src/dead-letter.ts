import { consoleLogger, type Logger, type TransactionRunner } from './ports.js';

/**
 * Dead letters of one service (data-governance design §8b.1, #258). A message is moved from `<queue>.dlq` into the
 * `dead_letter` table first; staff then replay or park it there. Replay sends the same bytes to the same queue, so
 * the consumer's dedupe by eventId still holds. The SQL is in dead-letter-mysql.ts, RabbitMQ in dead-letter-amqp.ts,
 * the four HTTP operations in dead-letter-api.ts.
 */

export const DEAD_LETTER_STATUSES = ['OPEN', 'PROPOSED', 'REPLAYED', 'PARKED'] as const;
export type DeadLetterStatus = (typeof DEAD_LETTER_STATUSES)[number];

/** Status after each action; FAILED_AGAIN is the store's (`record`). */
const NEXT_STATUS = {
  PROPOSED: 'PROPOSED',
  APPROVED: 'REPLAYED',
  REFUSED: 'OPEN',
  REPLAYED: 'REPLAYED',
  PARKED: 'PARKED',
  CANCELLED: 'OPEN',
} as const satisfies Record<string, DeadLetterStatus>;

type StaffAction = keyof typeof NEXT_STATUS;

/** A message as it came out of `<queue>.dlq`. The envelope fields are null when they cannot be read. */
export interface DeadMessage {
  queue: string;
  originalRoutingKey: string;
  eventId: string | null;
  eventType: string | null;
  correlationId: string | null;
  occurredAt: string | null;
  body: Buffer;
  /** AMQP properties, `headers` included. */
  properties: Record<string, unknown>;
  failedAt: Date;
}

/** A row of `dead_letter` without the message; times are ISO 8601 UTC. */
export interface DeadLetterSummary extends Omit<DeadMessage, 'body' | 'properties' | 'failedAt'> {
  deadLetterId: string;
  status: DeadLetterStatus;
  failureCount: number;
  firstFailedAt: string;
  lastFailedAt: string;
  proposedBy: string | null;
  proposedAt: string | null;
  lastReason: string | null;
}

export type StoredDeadLetter = DeadLetterSummary & Pick<DeadMessage, 'body' | 'properties'>;

/** `DeadLetter` of supplementary-services-api.yaml. Never the payload: it may hold personal data. */
export type DeadLetterView = DeadLetterSummary & { approvalRequired: boolean };

export interface DeadLetterPage {
  content: DeadLetterView[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface DeadLetterFilter {
  status: DeadLetterStatus | null;
  queue: string | null;
}

export interface DeadLetterAction {
  deadLetterId: string;
  action: StaffAction | 'FAILED_AGAIN';
  eventId: string | null;
  actorId: string | null;
  actorRole: string | null;
  reason: string | null;
  idempotencyKey: string | null;
}

export interface DeadLetterStore<Tx> {
  /** Inserts the message, or counts one more failure of the same (queue, eventId); REPLAYED then reopens as OPEN. */
  record(tx: Tx, message: DeadMessage): Promise<{ deadLetterId: string; failedAgain: boolean }>;
  /** Newest failure first. */
  page(
    tx: Tx,
    filter: DeadLetterFilter,
    page: number,
    size: number,
  ): Promise<{ content: DeadLetterSummary[]; totalElements: number }>;
  /** Reads the row and locks it until the transaction ends. */
  lock(tx: Tx, deadLetterId: string): Promise<StoredDeadLetter | null>;
  lockProposalsOf(tx: Tx, userId: string): Promise<Array<Pick<DeadLetterSummary, 'deadLetterId' | 'eventId'>>>;
  setStatus(tx: Tx, deadLetterId: string, status: DeadLetterStatus, proposedBy: string | null): Promise<void>;
  addAction(tx: Tx, action: DeadLetterAction): Promise<void>;
  actionByKey(tx: Tx, deadLetterId: string, idempotencyKey: string): Promise<DeadLetterAction | null>;
  /** Rows that wait for staff: OPEN and PROPOSED. */
  countWaiting(tx: Tx): Promise<number>;
}

/** A refused request, with its status and code of the shared error envelope. */
export class DeadLetterError extends Error {
  constructor(
    readonly status: 400 | 401 | 403 | 404 | 409 | 503,
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = 'DeadLetterError';
  }
}

const conflict = (message: string) => new DeadLetterError(409, 'DEAD_LETTER_STATE_CONFLICT', message);

export interface DeadLetterCommand {
  deadLetterId: string;
  actorId: string;
  actorRole: string;
  idempotencyKey: string;
  reason: string;
}

export interface DeadLettersOptions<Tx> {
  store: DeadLetterStore<Tx>;
  transactions: TransactionRunner<Tx>;
  /** Sends the message back to its own queue; resolves only once the broker confirmed it. */
  send: (letter: StoredDeadLetter) => Promise<void>;
  /** Consumer queues whose replay an ADMIN approves (§8b.1): money, security and evidence. */
  approvalQueues: readonly string[];
  logger?: Logger;
}

export class DeadLetters<Tx> {
  private readonly logger: Logger;

  constructor(private readonly options: DeadLettersOptions<Tx>) {
    this.logger = options.logger ?? consoleLogger;
  }

  /** Stores a message of `<queue>.dlq`; the caller acks it only after this resolved. */
  async record(message: DeadMessage): Promise<void> {
    const { store, transactions } = this.options;
    const { queue, eventId, eventType } = message;
    const { deadLetterId, failedAgain } = await transactions.inTransaction(async (tx) => {
      const recorded = await store.record(tx, message);
      if (recorded.failedAgain) {
        await store.addAction(tx, {
          deadLetterId: recorded.deadLetterId,
          action: 'FAILED_AGAIN',
          eventId,
          actorId: null,
          actorRole: null,
          reason: null,
          idempotencyKey: null,
        });
      }
      return recorded;
    });
    this.logger.warn('Dead letter stored', { deadLetterId, queue, eventId, eventType, failedAgain });
  }

  async page(filter: DeadLetterFilter, page: number, size: number): Promise<DeadLetterPage> {
    const { store, transactions } = this.options;
    const { content, totalElements } = await transactions.inTransaction((tx) => store.page(tx, filter, page, size));
    return {
      content: content.map((letter) => this.view(letter)),
      page,
      size,
      totalElements,
      totalPages: Math.ceil(totalElements / size),
    };
  }

  countWaiting(): Promise<number> {
    const { store, transactions } = this.options;
    return transactions.inTransaction((tx) => store.countWaiting(tx));
  }

  /** From OPEN or PARKED: sends the message, or proposes it when its queue needs an ADMIN. */
  replay(command: DeadLetterCommand): Promise<DeadLetterView> {
    return this.act(command, ['REPLAYED', 'PROPOSED'], async (letter) => {
      requireStatus(letter, 'OPEN', 'PARKED');
      if (letter.eventId === null) throw conflict('The envelope cannot be read: the message can only be parked');
      if (this.needsApproval(letter)) return 'PROPOSED';
      await this.send(letter);
      return 'REPLAYED';
    });
  }

  /** From PROPOSED, by someone other than the proposer: sends the message, or puts it back to OPEN. */
  decide(command: DeadLetterCommand, approve: boolean): Promise<DeadLetterView> {
    return this.act(command, [approve ? 'APPROVED' : 'REFUSED'], async (letter) => {
      requireStatus(letter, 'PROPOSED');
      if (letter.proposedBy === command.actorId) {
        throw new DeadLetterError(409, 'SAME_ACTOR', 'The proposer cannot decide on their own proposal');
      }
      if (!approve) return 'REFUSED';
      await this.send(letter);
      return 'APPROVED';
    });
  }

  /** From OPEN: the message can no longer be processed; it is kept. */
  park(command: DeadLetterCommand): Promise<DeadLetterView> {
    return this.act(command, ['PARKED'], async (letter) => {
      requireStatus(letter, 'OPEN');
      return 'PARKED';
    });
  }

  /** The proposer's account was locked: their pending proposals go back to OPEN. Doing it twice changes nothing. */
  async cancelProposalsOf(userId: string, lockEventId: string): Promise<void> {
    const { store, transactions } = this.options;
    const cancelled = await transactions.inTransaction(async (tx) => {
      const letters = await store.lockProposalsOf(tx, userId);
      for (const { deadLetterId, eventId } of letters) {
        await store.setStatus(tx, deadLetterId, NEXT_STATUS.CANCELLED, null);
        await store.addAction(tx, {
          deadLetterId,
          action: 'CANCELLED',
          eventId,
          actorId: null,
          actorRole: null,
          reason: `The proposer's account was locked (event ${lockEventId})`,
          idempotencyKey: null,
        });
      }
      return letters.length;
    });
    if (cancelled > 0) this.logger.info('Replay proposals cancelled, proposer locked', { userId, cancelled });
  }

  private async act(
    command: DeadLetterCommand,
    outcomes: readonly StaffAction[],
    step: (letter: StoredDeadLetter) => Promise<StaffAction>,
  ): Promise<DeadLetterView> {
    const { store, transactions } = this.options;
    const { deadLetterId, actorId, actorRole, idempotencyKey, reason } = command;
    // The message is sent before the commit: no confirm rolls everything back, and if the commit itself fails the
    // letter can be replayed again, which the consumer's dedupe makes harmless.
    return transactions.inTransaction(async (tx) => {
      const letter = await store.lock(tx, deadLetterId);
      if (!letter) throw new DeadLetterError(404, 'NOT_FOUND', 'Unknown dead letter');
      const earlier = await store.actionByKey(tx, deadLetterId, idempotencyKey);
      if (earlier) {
        const same =
          (outcomes as readonly string[]).includes(earlier.action) &&
          earlier.actorId === actorId &&
          earlier.reason === reason;
        if (!same) throw conflict('This Idempotency-Key was already used for another request');
        return this.view(letter);
      }
      const action = await step(letter);
      const { eventId, queue } = letter;
      await store.setStatus(tx, deadLetterId, NEXT_STATUS[action], action === 'PROPOSED' ? actorId : null);
      await store.addAction(tx, { deadLetterId, action, eventId, actorId, actorRole, reason, idempotencyKey });
      this.logger.info(`Dead letter ${action}`, { deadLetterId, queue, eventId, actorId, actorRole });
      return this.view((await store.lock(tx, deadLetterId))!);
    });
  }

  private async send(letter: StoredDeadLetter): Promise<void> {
    try {
      await this.options.send(letter);
    } catch (err) {
      this.logger.error('Dead letter not sent', {
        deadLetterId: letter.deadLetterId,
        queue: letter.queue,
        error: err instanceof Error ? err.message : String(err),
      });
      throw new DeadLetterError(503, 'SERVICE_UNAVAILABLE', 'RabbitMQ did not confirm the message; nothing changed');
    }
  }

  private needsApproval(letter: { queue: string }): boolean {
    return this.options.approvalQueues.includes(letter.queue);
  }

  /** Field by field, so that the body and the headers never reach a response. */
  private view(letter: DeadLetterSummary): DeadLetterView {
    return {
      deadLetterId: letter.deadLetterId,
      queue: letter.queue,
      originalRoutingKey: letter.originalRoutingKey,
      eventId: letter.eventId,
      eventType: letter.eventType,
      correlationId: letter.correlationId,
      occurredAt: letter.occurredAt,
      status: letter.status,
      approvalRequired: this.needsApproval(letter),
      failureCount: letter.failureCount,
      firstFailedAt: letter.firstFailedAt,
      lastFailedAt: letter.lastFailedAt,
      proposedBy: letter.proposedBy,
      proposedAt: letter.proposedAt,
      lastReason: letter.lastReason,
    };
  }
}

function requireStatus(letter: DeadLetterSummary, ...allowed: DeadLetterStatus[]): void {
  if (!allowed.includes(letter.status)) {
    throw conflict(`The dead letter is ${letter.status}; this action needs ${allowed.join(' or ')}`);
  }
}
