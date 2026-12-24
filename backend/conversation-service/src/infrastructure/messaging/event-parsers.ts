import { NonRetryableError, type EventEnvelope } from '@agricontract/eventing';
import type {
  ContractCreated,
  ListingIntroduced,
  RfqClosed,
  RfqUpdated,
  TermsRevised,
} from '../../application/event-handlers';
import { termination } from '../../application/event-handlers';
import type { ContractLifecycle } from '../../application/ports';
import { isUuid } from '../../application/conversation.use-cases';

/*
 * Payload checks of the consumed events (golden-flow-events.yaml). Only the
 * fields this service uses are read, and each is checked; other fields are
 * left alone, so a producer that starts sending a planned field
 * (x-planned-properties) does not dead-letter its events here. A payload
 * that fails is NonRetryableError: straight to the DLQ.
 */

class PayloadReader {
  constructor(
    private readonly envelope: EventEnvelope,
    private readonly payload: Record<string, unknown>,
  ) {}

  static of(envelope: EventEnvelope): PayloadReader {
    const payload = envelope.payload as unknown;
    if (
      typeof payload !== 'object' ||
      payload === null ||
      Array.isArray(payload)
    ) {
      throw new NonRetryableError(
        `${envelope.eventType} ${envelope.eventId}: payload must be an object`,
      );
    }
    return new PayloadReader(envelope, payload as Record<string, unknown>);
  }

  error(problem: string): NonRetryableError {
    return new NonRetryableError(
      `${this.envelope.eventType} ${this.envelope.eventId}: ${problem}`,
    );
  }

  uuid(field: string): string {
    const value = this.payload[field];
    if (!isUuid(value)) throw this.error(`field "${field}" must be a UUID`);
    return value.toLowerCase();
  }

  /** Absent or null is null (the planned D131/D132 fields). */
  nullableUuid(field: string): string | null {
    const value = this.payload[field];
    return value === undefined || value === null ? null : this.uuid(field);
  }

  positiveInteger(field: string): number {
    const value = this.payload[field];
    if (
      typeof value !== 'number' ||
      !Number.isSafeInteger(value) ||
      value < 1
    ) {
      throw this.error(`field "${field}" must be an integer of 1 or more`);
    }
    return value;
  }

  matching(field: string, pattern: RegExp): string {
    const value = this.payload[field];
    if (typeof value !== 'string' || !pattern.test(value)) {
      throw this.error(`field "${field}" must match ${String(pattern)}`);
    }
    return value;
  }
}

const SCORE = /^[0-9]{1,3}\.[0-9]+$/;
const TERMINATION_TYPES =
  /^(WITHDRAW_OFFER|MUTUAL_TERMINATION|MUTUAL_REPLACEMENT|TERMINATION_FOR_BREACH|TERMINATION_FOR_FORCE_MAJEURE|ACTIVATION_FAILURE)$/;

export function parseListingIntroduced(
  envelope: EventEnvelope,
): ListingIntroduced {
  const p = PayloadReader.of(envelope);
  const score = p.matching('score', SCORE);
  if (score.length > 20) throw p.error('field "score" is too long');
  return {
    introductionId: p.uuid('introductionId'),
    rfqId: p.uuid('rfqId'),
    rfqVersion: p.positiveInteger('rfqVersion'),
    buyerOrganizationId: p.uuid('buyerOrganizationId'),
    sellerOrganizationId: p.uuid('sellerOrganizationId'),
    listingId: p.uuid('listingId'),
    score,
  };
}

export function parseContractCreated(envelope: EventEnvelope): ContractCreated {
  const p = PayloadReader.of(envelope);
  return {
    contractId: p.uuid('contractId'),
    rfqId: p.nullableUuid('rfqId'),
    buyerOrganizationId: p.nullableUuid('buyerOrganizationId'),
    sellerOrganizationId: p.nullableUuid('sellerOrganizationId'),
  };
}

const LIFECYCLE: Record<
  string,
  Pick<ContractLifecycle, 'status' | 'systemEvent'>
> = {
  'contract.signed': { status: 'SIGNED', systemEvent: 'CONTRACT_SIGNED' },
  'contract.activated': { status: 'ACTIVE', systemEvent: 'CONTRACT_ACTIVATED' },
  'contract.withdrawn': { status: 'WITHDRAWN', systemEvent: 'OFFER_WITHDRAWN' },
  'contract.settled': { status: 'SETTLED', systemEvent: 'CONTRACT_SETTLED' },
  // The contract is over: contract-service publishes only this event when
  // activation fails, never contract.terminated (ACTIVATION_FAILURE).
  'contract.activation_failed': {
    status: 'ACTIVATION_FAILED',
    systemEvent: 'CONTRACT_TERMINATED',
  },
};

export function parseContractLifecycle(
  envelope: EventEnvelope,
): ContractLifecycle {
  const p = PayloadReader.of(envelope);
  const contractId = p.uuid('contractId');
  const occurredAt = new Date(envelope.occurredAt);
  if (envelope.eventType === 'contract.terminated') {
    return {
      contractId,
      occurredAt,
      ...termination(p.matching('terminationType', TERMINATION_TYPES)),
    };
  }
  const meaning = LIFECYCLE[envelope.eventType];
  if (!meaning) throw p.error('not a contract lifecycle event');
  return { contractId, occurredAt, ...meaning };
}

export function parseTermsRevised(envelope: EventEnvelope): TermsRevised {
  return {
    contractId: PayloadReader.of(envelope).uuid('contractId'),
    occurredAt: new Date(envelope.occurredAt),
  };
}

export function parseRfqUpdated(envelope: EventEnvelope): RfqUpdated {
  const p = PayloadReader.of(envelope);
  return {
    rfqId: p.uuid('rfqId'),
    rfqVersion: p.positiveInteger('rfqVersion'),
    buyerOrganizationId: p.uuid('buyerOrganizationId'),
  };
}

export function parseRfqClosed(envelope: EventEnvelope): RfqClosed {
  const p = PayloadReader.of(envelope);
  return {
    rfqId: p.uuid('rfqId'),
    buyerOrganizationId: p.uuid('buyerOrganizationId'),
  };
}
