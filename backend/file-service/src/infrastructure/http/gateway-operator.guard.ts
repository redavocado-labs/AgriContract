import {
  ForbiddenException,
  Injectable,
  UnauthorizedException,
  type CanActivate,
  type ExecutionContext,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { createHash, timingSafeEqual } from 'node:crypto';
import type { Request } from 'express';
import type { AppConfig } from '../../config/env.validation';

/**
 * The /api/v1/admin routes come through the API gateway, which checks the JWT
 * and sends X-Gateway-Secret, X-User-Id and X-User-Role (comma-separated
 * realm roles). A request without the right secret is 401; a caller who is
 * not OPERATOR is 403 (supplementary-services-api.yaml x-auth: OPERATOR).
 */
@Injectable()
export class GatewayOperatorGuard implements CanActivate {
  private readonly expected: Buffer;

  constructor(config: ConfigService<AppConfig, true>) {
    this.expected = digest(
      config.get('gatewayInternalSecret', { infer: true }),
    );
  }

  canActivate(context: ExecutionContext): boolean {
    const { headers } = context.switchToHttp().getRequest<Request>();
    const secret = headers['x-gateway-secret'];
    if (
      typeof secret !== 'string' ||
      secret === '' ||
      !timingSafeEqual(digest(secret), this.expected)
    ) {
      throw new UnauthorizedException();
    }
    const userId = headers['x-user-id'];
    const roles = headers['x-user-role'];
    if (
      typeof userId !== 'string' ||
      userId.trim() === '' ||
      typeof roles !== 'string'
    ) {
      throw new UnauthorizedException();
    }
    if (!roles.split(',').some((r) => r.trim().toUpperCase() === 'OPERATOR')) {
      throw new ForbiddenException();
    }
    return true;
  }
}

function digest(value: string): Buffer {
  return createHash('sha256').update(value, 'utf8').digest();
}
