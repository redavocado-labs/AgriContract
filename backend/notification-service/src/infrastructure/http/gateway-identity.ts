import { createHash, timingSafeEqual } from 'node:crypto';
import type { IncomingHttpHeaders } from 'node:http';

export class GatewayIdentityError extends Error {
  constructor() {
    super('No gateway identity');
    this.name = 'GatewayIdentityError';
  }
}

const digest = (value: string): Buffer =>
  createHash('sha256').update(value, 'utf8').digest();

/**
 * The caller of a user-facing route (/api/v1/notifications/**, /ws/v1/notifications):
 * the API gateway checks the JWT, strips the client's X-User-* headers and adds
 * X-User-Id and X-Gateway-Secret (api-gateway design §2). Without the right
 * secret the request did not come through the gateway. Same check for HTTP
 * and the websocket handshake. Hashed before the constant-time comparison,
 * as InternalSecretGuard does.
 */
export function gatewayUserId(
  headers: IncomingHttpHeaders,
  gatewaySecret: string,
): string {
  const secret = headers['x-gateway-secret'];
  const userId = headers['x-user-id'];
  if (
    typeof secret !== 'string' ||
    secret === '' ||
    !timingSafeEqual(digest(secret), digest(gatewaySecret)) ||
    typeof userId !== 'string' ||
    userId.trim() === '' ||
    userId.length > 255
  ) {
    throw new GatewayIdentityError();
  }
  return userId.trim();
}
