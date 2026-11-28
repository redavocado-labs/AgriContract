import { Controller, Get, Inject, Query, Req, UseFilters } from '@nestjs/common';
import type { IncomingMessage } from 'node:http';
import type { ReportReader } from '../../application/port';
import { getEscrowEffectiveness, getForceMajeureTrends, getTerminationReport } from '../../application/usecase/getReports';
import type { EscrowEffectivenessReport, ForceMajeureTrendReport, TerminationReport } from '../../domain/reports';
import type { Config } from '../config';
import { CONFIG, REPORT_READER } from '../nest/tokens';
import { requireAdmin } from './auth';
import { ReportsErrorFilter } from './reports.filter';

/**
 * UC53 (supplementary-services-api.yaml /api/v1/analytics/*, design §4, D103). HTTP mapping only: ADMIN
 * check, raw query string to the use case, report out.
 */
@Controller('api/v1/analytics')
@UseFilters(ReportsErrorFilter)
export class ReportsController {
  constructor(
    @Inject(REPORT_READER) private readonly reader: ReportReader,
    @Inject(CONFIG) private readonly config: Pick<Config, 'gatewaySecret'>,
  ) {}

  @Get('terminations')
  terminations(@Req() req: IncomingMessage, @Query('year') year?: string): Promise<TerminationReport> {
    requireAdmin(req.headers, this.config.gatewaySecret);
    return getTerminationReport(this.reader, year);
  }

  @Get('escrow-effectiveness')
  escrowEffectiveness(@Req() req: IncomingMessage, @Query('month') month?: string): Promise<EscrowEffectivenessReport> {
    requireAdmin(req.headers, this.config.gatewaySecret);
    return getEscrowEffectiveness(this.reader, month);
  }

  @Get('force-majeure-trends')
  forceMajeureTrends(@Req() req: IncomingMessage, @Query('year') year?: string): Promise<ForceMajeureTrendReport> {
    requireAdmin(req.headers, this.config.gatewaySecret);
    return getForceMajeureTrends(this.reader, year);
  }
}
