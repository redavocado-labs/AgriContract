import {
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Post,
  Put,
  Req,
  UnauthorizedException,
  UseFilters,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { Request } from 'express';
import {
  MyNotificationsUseCases,
  type NotificationPage,
  type NotificationPreferencesView,
} from '../../application/my-notifications.use-cases';
import type { AppConfig } from '../../config/env.validation';
import { ErrorEnvelopeFilter } from './error-envelope.filter';
import { GatewayIdentityError, gatewayUserId } from './gateway-identity';
import { readJsonBody } from './json-body';

/**
 * The caller's in-app notifications and email preferences (design §11.4,
 * supplementary-services-api.yaml), routed by the API gateway (#906).
 */
@Controller('api/v1/notifications')
@UseFilters(ErrorEnvelopeFilter)
export class MyNotificationsController {
  private readonly gatewaySecret: string;

  constructor(
    private readonly useCases: MyNotificationsUseCases,
    config: ConfigService<AppConfig, true>,
  ) {
    this.gatewaySecret = config.get('gatewayInternalSecret', { infer: true });
  }

  @Get('mine')
  list(@Req() req: Request): Promise<NotificationPage> {
    return this.useCases.list(this.caller(req), req.query);
  }

  @Post('mine/read')
  @HttpCode(HttpStatus.NO_CONTENT)
  async markRead(@Req() req: Request): Promise<void> {
    const userId = this.caller(req);
    await this.useCases.markRead(userId, await readJsonBody(req));
  }

  @Get('preferences')
  preferences(@Req() req: Request): Promise<NotificationPreferencesView> {
    return this.useCases.getPreferences(this.caller(req));
  }

  @Put('preferences')
  async updatePreferences(
    @Req() req: Request,
  ): Promise<NotificationPreferencesView> {
    const userId = this.caller(req);
    return this.useCases.updatePreferences(
      userId,
      req.headers['idempotency-key'],
      await readJsonBody(req),
    );
  }

  /** Before the body is read: an unauthenticated call never has it read. */
  private caller(req: Request): string {
    try {
      return gatewayUserId(req.headers, this.gatewaySecret);
    } catch (err) {
      if (err instanceof GatewayIdentityError)
        throw new UnauthorizedException();
      throw err;
    }
  }
}
