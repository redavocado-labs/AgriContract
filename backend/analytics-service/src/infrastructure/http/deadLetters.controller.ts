import { Controller, Get, HttpCode, Inject, Param, Post, Req, UseFilters } from '@nestjs/common';
import {
  DeadLetterApi,
  DeadLetterError,
  type DeadLetterPage,
  type DeadLetterRequest,
  type DeadLetterView,
  type DeadLetters,
} from '@agricontract/eventing';
import type { Config } from '../config';
import { CONFIG, DEAD_LETTERS } from '../nest/tokens';
import { ReportsErrorFilter } from './reports.filter';

/** Dead letters of this service, for staff (supplementary-services-api.yaml); DeadLetterApi checks caller and input. */
@Controller('api/v1/admin/dlq/analytics/messages')
@UseFilters(ReportsErrorFilter)
export class DeadLettersController {
  constructor(
    @Inject(DEAD_LETTERS) private readonly deadLetters: () => DeadLetters<unknown> | undefined,
    @Inject(CONFIG) private readonly config: Pick<Config, 'gatewaySecret'>,
  ) {}

  @Get()
  async list(@Req() req: DeadLetterRequest): Promise<DeadLetterPage> {
    return this.api().list(req);
  }

  @Post(':deadLetterId/replay')
  @HttpCode(200)
  async replay(@Req() req: DeadLetterRequest, @Param('deadLetterId') id: string): Promise<DeadLetterView> {
    return this.api().replay(req, id);
  }

  @Post(':deadLetterId/decision')
  @HttpCode(200)
  async decide(@Req() req: DeadLetterRequest, @Param('deadLetterId') id: string): Promise<DeadLetterView> {
    return this.api().decide(req, id);
  }

  @Post(':deadLetterId/park')
  @HttpCode(200)
  async park(@Req() req: DeadLetterRequest, @Param('deadLetterId') id: string): Promise<DeadLetterView> {
    return this.api().park(req, id);
  }

  private api(): DeadLetterApi {
    const letters = this.deadLetters();
    if (!letters) throw new DeadLetterError(503, 'SERVICE_UNAVAILABLE', 'The service is starting');
    return new DeadLetterApi(letters, this.config.gatewaySecret);
  }
}
