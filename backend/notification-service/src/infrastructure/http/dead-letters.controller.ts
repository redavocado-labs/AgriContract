import {
  Controller,
  Get,
  HttpCode,
  Param,
  Post,
  Req,
  UseFilters,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  DeadLetterApi,
  type DeadLetterPage,
  type DeadLetterView,
} from '@agricontract/eventing';
import type { Request } from 'express';
import type { AppConfig } from '../../config/env.validation';
import { DeadLetterIntake } from '../messaging/dead-letter.intake';
import { ErrorEnvelopeFilter } from './error-envelope.filter';

/** Dead letters of this service, for staff (supplementary-services-api.yaml); DeadLetterApi checks caller and input. */
@Controller('api/v1/admin/dlq/notification/messages')
@UseFilters(ErrorEnvelopeFilter)
export class DeadLettersController {
  private readonly api: DeadLetterApi;

  constructor(
    deadLetters: DeadLetterIntake,
    config: ConfigService<AppConfig, true>,
  ) {
    this.api = new DeadLetterApi(
      deadLetters.letters,
      config.get('gatewayInternalSecret', { infer: true }),
    );
  }

  @Get()
  list(@Req() req: Request): Promise<DeadLetterPage> {
    return this.api.list(req);
  }

  @Post(':deadLetterId/replay')
  @HttpCode(200)
  replay(
    @Req() req: Request,
    @Param('deadLetterId') id: string,
  ): Promise<DeadLetterView> {
    return this.api.replay(req, id);
  }

  @Post(':deadLetterId/decision')
  @HttpCode(200)
  decide(
    @Req() req: Request,
    @Param('deadLetterId') id: string,
  ): Promise<DeadLetterView> {
    return this.api.decide(req, id);
  }

  @Post(':deadLetterId/park')
  @HttpCode(200)
  park(
    @Req() req: Request,
    @Param('deadLetterId') id: string,
  ): Promise<DeadLetterView> {
    return this.api.park(req, id);
  }
}
