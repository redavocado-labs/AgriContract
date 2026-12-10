import { Logger } from '@nestjs/common';
import { DependencyUnavailableError } from '../../application/errors';
import type {
  DisputeStatusPort,
  ListingOwnerPort,
  RfqOwner,
  RfqSummary,
  RfqSummaryPort,
} from '../../application/ports';
import { internalGet, type InternalHttpOptions } from './internal-http';

/**
 * contract-service getContractDisputeStatus, asked right before every staff
 * read (design §2.4). Fail-closed: no answer is DependencyUnavailableError,
 * and a contract contract-service does not know has no open dispute.
 */
export class DisputeStatusClient implements DisputeStatusPort {
  constructor(private readonly http: InternalHttpOptions) {}

  async isOpen(contractId: string): Promise<boolean> {
    const answer = await internalGet(
      this.http,
      'contract-service',
      `/internal/v1/contracts/${encodeURIComponent(contractId)}/dispute-status`,
    );
    if (answer.status === 404) return false;
    const body = answer.body as { contractId?: unknown; open?: unknown } | null;
    if (body?.contractId !== contractId || typeof body.open !== 'boolean') {
      throw new DependencyUnavailableError(
        'contract-service',
        'INVALID_RESPONSE',
      );
    }
    return body.open;
  }
}

/**
 * rfq-service getRfqSummaryInternal. For the view, rfqSummary is nullable,
 * so a failure only leaves it out (logged): the conversation is still shown.
 * For the owner check (D150) a failure is DependencyUnavailableError.
 */
export class RfqSummaryClient implements RfqSummaryPort {
  private readonly logger = new Logger(RfqSummaryClient.name);

  constructor(private readonly http: InternalHttpOptions | null) {}

  async latest(rfqId: string): Promise<RfqSummary | null> {
    if (this.http === null) return null;
    try {
      const answer = await internalGet(
        this.http,
        'rfq-service',
        `/internal/v1/rfqs/${encodeURIComponent(rfqId)}/summary`,
      );
      if (answer.status === 404) return null;
      const body = answer.body as RfqSummary | null;
      if (typeof body !== 'object' || body === null || body.rfqId !== rfqId) {
        throw new DependencyUnavailableError('rfq-service', 'INVALID_RESPONSE');
      }
      return body;
    } catch (err) {
      this.logger.warn(
        `RFQ ${rfqId}: summary left out (${err instanceof Error ? err.message : String(err)})`,
      );
      return null;
    }
  }

  async owner(rfqId: string): Promise<RfqOwner | null> {
    if (this.http === null) {
      throw new DependencyUnavailableError('rfq-service', 'NOT_CONFIGURED');
    }
    const answer = await internalGet(
      this.http,
      'rfq-service',
      `/internal/v1/rfqs/${encodeURIComponent(rfqId)}/summary`,
    );
    if (answer.status === 404) return null;
    const body = answer.body as Partial<RfqSummary> | null;
    if (
      body?.rfqId !== rfqId ||
      typeof body.buyerOrganizationId !== 'string' ||
      typeof body.status !== 'string'
    ) {
      throw new DependencyUnavailableError('rfq-service', 'INVALID_RESPONSE');
    }
    return {
      buyerOrganizationId: body.buyerOrganizationId.toLowerCase(),
      status: body.status,
    };
  }
}

/** product-service getListingOwnerInternal (D150): fail-closed, a closed listing still answers. */
export class ListingOwnerClient implements ListingOwnerPort {
  constructor(private readonly http: InternalHttpOptions) {}

  async sellerOf(listingId: string): Promise<string | null> {
    const answer = await internalGet(
      this.http,
      'product-service',
      `/internal/v1/listings/${encodeURIComponent(listingId)}/owner`,
    );
    if (answer.status === 404) return null;
    const body = answer.body as {
      listingId?: unknown;
      sellerOrganizationId?: unknown;
    } | null;
    if (
      body?.listingId !== listingId ||
      typeof body.sellerOrganizationId !== 'string'
    ) {
      throw new DependencyUnavailableError(
        'product-service',
        'INVALID_RESPONSE',
      );
    }
    return body.sellerOrganizationId.toLowerCase();
  }
}
