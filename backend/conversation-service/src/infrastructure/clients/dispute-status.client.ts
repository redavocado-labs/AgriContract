import { DependencyUnavailableError } from '../../application/errors';
import type { DisputeStatusPort } from '../../application/ports';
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
