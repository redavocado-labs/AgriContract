import { Module } from '@nestjs/common';
import { DeadLettersController } from '../http/deadLetters.controller';
import { HealthController } from '../http/health.controller';
import { ReportsController } from '../http/reports.controller';
import { MysqlReportReader } from '../persistence/mysqlReports';
import { AnalyticsLifecycle } from './analytics.lifecycle';
import { AnalyticsModule } from './analytics.module';
import { DEAD_LETTERS, REPORT_READER } from './tokens';

@Module({
  imports: [AnalyticsModule],
  controllers: [HealthController, ReportsController, DeadLettersController],
  providers: [
    {
      // The reports read through the pool the lifecycle opens at startup (503 until then).
      provide: REPORT_READER,
      useFactory: (lifecycle: AnalyticsLifecycle) => new MysqlReportReader(() => lifecycle.queryPool()),
      inject: [AnalyticsLifecycle],
    },
    {
      provide: DEAD_LETTERS,
      useFactory: (lifecycle: AnalyticsLifecycle) => () => lifecycle.deadLetters(),
      inject: [AnalyticsLifecycle],
    },
  ],
})
export class AppModule {}
