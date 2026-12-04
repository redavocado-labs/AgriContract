import type { Clock, Membership, MembershipPort } from './ports';
import { AccessDeniedError } from './errors';

/** The caller, as the gateway names it (X-User-Id, X-User-Role). */
export interface Actor {
  userId: string;
  roles: readonly string[];
}

/** x-auth of the member routes. */
export const PARTY_ROLES = ['BUYER', 'SELLER'] as const;
/** x-auth of the staff routes (design §2.4). */
export const STAFF_ROLES = ['OPERATOR', 'ARBITRATOR'] as const;

export function requireRole(actor: Actor, allowed: readonly string[]): void {
  if (!actor.roles.some((role) => allowed.includes(role))) {
    throw new AccessDeniedError(
      'ROLE_FORBIDDEN',
      `Requires one of roles: ${allowed.join(', ')}`,
    );
  }
}

/**
 * The caller's organization, checked on every request (D132: a member who is
 * removed loses access at once). Reads may use user-service's short cache;
 * writes (`trade`) ask fresh and also need the TRADE permission, a VERIFIED
 * organization and no lock (design §4).
 */
export async function memberOf(
  memberships: MembershipPort,
  clock: Clock,
  actor: Actor,
  options: { trade: boolean },
): Promise<Membership> {
  const membership = await memberships.find(actor.userId, {
    fresh: options.trade,
  });
  if (membership === null) {
    throw new AccessDeniedError(
      'NOT_ORGANIZATION_MEMBER',
      'The caller is not a member of an organization',
    );
  }
  if (membership.suspended) {
    throw new AccessDeniedError('MEMBER_SUSPENDED', 'The member is suspended');
  }
  if (!options.trade) return membership;

  if (!membership.permissions.includes('TRADE')) {
    throw new AccessDeniedError(
      'TRADE_PERMISSION_REQUIRED',
      'Requires the TRADE permission of the organization',
    );
  }
  if (membership.organizationStatus !== 'VERIFIED') {
    throw new AccessDeniedError(
      'ORGANIZATION_NOT_VERIFIED',
      'The organization is not verified',
    );
  }
  if (
    membership.lockedUntil !== null &&
    membership.lockedUntil.getTime() > clock.now().getTime()
  ) {
    throw new AccessDeniedError(
      'ORGANIZATION_LOCKED',
      'The organization is locked',
    );
  }
  return membership;
}
