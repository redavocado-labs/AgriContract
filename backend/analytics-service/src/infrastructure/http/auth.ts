import { timingSafeEqual } from 'node:crypto';
import type { IncomingHttpHeaders } from 'node:http';
import { HttpError } from './errors';

/**
 * Identity comes from the API gateway, same contract as the other services: the gateway validates the
 * Keycloak JWT and injects X-User-Id / X-User-Role (comma-separated realm roles) plus X-Gateway-Secret.
 * The reports are ADMIN only, with no fallback to another staff role (data-governance §5.4); the gateway
 * already gates the path on ADMIN, this is the service's own check.
 */
export function requireAdmin(headers: IncomingHttpHeaders, gatewaySecret: string): void {
  const secret = single(headers['x-gateway-secret']);
  if (!gatewaySecret || !secret || !safeEqual(secret, gatewaySecret)) {
    throw new HttpError(403, 'GATEWAY_IDENTITY_REQUIRED', 'Request must come through the API gateway');
  }
  const userId = single(headers['x-user-id'])?.trim();
  const roles = (single(headers['x-user-role']) ?? '')
    .split(',')
    .map((r) => r.trim().toUpperCase())
    .filter((r) => r.length > 0);
  if (!userId || roles.length === 0) {
    throw new HttpError(403, 'GATEWAY_IDENTITY_REQUIRED', 'Missing authenticated user identity');
  }
  if (!roles.includes('ADMIN')) throw new HttpError(403, 'FORBIDDEN', 'Analytics reports require the ADMIN role');
}

function single(value: string | string[] | undefined): string | undefined {
  return Array.isArray(value) ? value[0] : value;
}

function safeEqual(a: string, b: string): boolean {
  const ab = Buffer.from(a, 'utf8');
  const bb = Buffer.from(b, 'utf8');
  return ab.length === bb.length && timingSafeEqual(ab, bb);
}
