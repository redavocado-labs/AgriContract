import { timingSafeEqual } from 'node:crypto';
import type { IncomingHttpHeaders } from 'node:http';
import type { Actor } from '../../application/access';
import { isUuid } from '../../application/conversation.use-cases';

/** No gateway identity on the request: 401, as an unsigned caller. */
export class GatewayIdentityError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'GatewayIdentityError';
  }
}

/**
 * Identity comes from the API gateway (api-gateway design §2): it checks the
 * Keycloak JWT, strips Authorization and the client's X-User-* headers, and
 * adds X-User-Id, X-User-Role (comma-separated roles) and X-Gateway-Secret.
 * A request without the right secret did not come through the gateway.
 * Used for HTTP and for the websocket handshake alike.
 */
export function authenticate(
  headers: IncomingHttpHeaders,
  gatewaySecret: string,
): Actor {
  const secret = single(headers['x-gateway-secret']);
  if (!secret || !safeEqual(secret, gatewaySecret)) {
    throw new GatewayIdentityError('Request must come through the API gateway');
  }
  const userId = single(headers['x-user-id'])?.trim();
  const roles = (single(headers['x-user-role']) ?? '')
    .split(',')
    .map((role) => role.trim().toUpperCase())
    .filter((role) => role.length > 0);
  if (!isUuid(userId) || roles.length === 0) {
    throw new GatewayIdentityError('Missing authenticated user identity');
  }
  return { userId: userId.toLowerCase(), roles };
}

function single(value: string | string[] | undefined): string | undefined {
  return Array.isArray(value) ? value[0] : value;
}

function safeEqual(a: string, b: string): boolean {
  const ab = Buffer.from(a, 'utf8');
  const bb = Buffer.from(b, 'utf8');
  return ab.length === bb.length && timingSafeEqual(ab, bb);
}
