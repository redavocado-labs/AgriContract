import { DependencyUnavailableError } from '../../application/errors';
import type { ListingOwnerPort } from '../../application/ports';
import { internalGet, type InternalHttpOptions } from './internal-http';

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
