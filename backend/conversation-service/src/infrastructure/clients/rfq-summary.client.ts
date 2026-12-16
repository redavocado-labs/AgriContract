import { Logger } from '@nestjs/common';
import { DependencyUnavailableError } from '../../application/errors';
import type {
  RfqOwner,
  RfqSummary,
  RfqSummaryPort,
} from '../../application/ports';
import { internalGet, type InternalHttpOptions } from './internal-http';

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
      // The public conversation view leaves the buyer organization out (RfqSummary, D150).
      const summary: RfqSummary = { ...body };
      delete summary.buyerOrganizationId;
      return summary;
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
