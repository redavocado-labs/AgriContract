import { DependencyUnavailableError } from '../../application/errors';
import type { Membership, MembershipPort } from '../../application/ports';
import { internalGet, type InternalHttpOptions } from './internal-http';

const TRADING_ROLES = ['BUYER', 'SELLER'];
const ORGANIZATION_STATUSES = [
  'PENDING_REVIEW',
  'VERIFIED',
  'REJECTED',
  'SUSPENDED',
];

/** OrganizationMembershipInternal, checked field by field; null if it does not match. */
export function parseMembership(body: unknown): Membership | null {
  if (typeof body !== 'object' || body === null) return null;
  const b = body as Record<string, unknown>;
  const lockedUntil =
    b.lockedUntil === null || b.lockedUntil === undefined
      ? null
      : typeof b.lockedUntil === 'string' &&
          !Number.isNaN(Date.parse(b.lockedUntil))
        ? new Date(b.lockedUntil)
        : undefined;
  if (
    typeof b.userId !== 'string' ||
    typeof b.organizationId !== 'string' ||
    !TRADING_ROLES.includes(b.tradingRole as string) ||
    !ORGANIZATION_STATUSES.includes(b.organizationStatus as string) ||
    !Array.isArray(b.permissions) ||
    !b.permissions.every((p) => typeof p === 'string') ||
    typeof b.suspended !== 'boolean' ||
    lockedUntil === undefined
  ) {
    return null;
  }
  return {
    userId: b.userId,
    organizationId: b.organizationId.toLowerCase(),
    organizationName:
      typeof b.organizationName === 'string' ? b.organizationName : null,
    tradingRole: b.tradingRole as Membership['tradingRole'],
    organizationStatus:
      b.organizationStatus as Membership['organizationStatus'],
    lockedUntil,
    permissions: b.permissions,
    suspended: b.suspended,
  };
}

/**
 * user-service getOrganizationMembershipInternal, with the short cache the
 * contract allows for read checks only: a fresh request (a write) always
 * asks, and refreshes the cache. "Not a member" is never cached, so a member
 * added is seen at once; a member removed is refused by every write at once
 * and by reads within `cacheMs`.
 */
export class MembershipClient implements MembershipPort {
  private readonly cache = new Map<string, { value: Membership; at: number }>();

  constructor(
    private readonly http: InternalHttpOptions,
    private readonly cacheMs: number,
    private readonly now: () => number = Date.now,
  ) {}

  async find(
    userId: string,
    options: { fresh: boolean },
  ): Promise<Membership | null> {
    const cached = this.cache.get(userId);
    if (!options.fresh && cached && this.now() - cached.at < this.cacheMs) {
      return cached.value;
    }
    const answer = await internalGet(
      this.http,
      'user-service',
      `/internal/v1/organizations/members/${encodeURIComponent(userId)}`,
    );
    if (answer.status === 404) {
      this.cache.delete(userId);
      return null;
    }
    const membership = parseMembership(answer.body);
    if (
      membership === null ||
      membership.userId.toLowerCase() !== userId.toLowerCase()
    ) {
      throw new DependencyUnavailableError('user-service', 'INVALID_RESPONSE');
    }
    this.cache.set(userId, { value: membership, at: this.now() });
    if (this.cache.size > 10_000) {
      const oldest = this.cache.keys().next().value;
      if (oldest !== undefined) this.cache.delete(oldest);
    }
    return membership;
  }
}
