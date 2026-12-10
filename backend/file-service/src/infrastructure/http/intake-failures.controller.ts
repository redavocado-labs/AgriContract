import { Controller, Get, Query, UseFilters, UseGuards } from '@nestjs/common';
import {
  ListIntakeFailuresUseCase,
  type IntakeFailurePage,
} from '../../application/list-intake-failures.use-case';
import { ErrorEnvelopeFilter } from './error-envelope.filter';
import { GatewayOperatorGuard } from './gateway-operator.guard';

/** listEmailIntakeFailures: 200, 400 for page/size, 401 off-gateway, 403 not OPERATOR. */
@Controller('api/v1/admin/files/email-intake-failures')
@UseGuards(GatewayOperatorGuard)
@UseFilters(ErrorEnvelopeFilter)
export class IntakeFailuresController {
  constructor(private readonly list: ListIntakeFailuresUseCase) {}

  @Get()
  get(
    @Query('page') page?: string,
    @Query('size') size?: string,
  ): Promise<IntakeFailurePage> {
    return this.list.execute(page, size);
  }
}
