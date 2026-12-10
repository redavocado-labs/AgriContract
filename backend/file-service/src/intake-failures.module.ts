import { Module } from '@nestjs/common';
import type { Pool } from 'mysql2/promise';
import { ListIntakeFailuresUseCase } from './application/list-intake-failures.use-case';
import { GatewayOperatorGuard } from './infrastructure/http/gateway-operator.guard';
import { IntakeFailuresController } from './infrastructure/http/intake-failures.controller';
import { MYSQL_POOL } from './infrastructure/persistence/mysql.provider';
import { IntakeFailuresMysqlReader } from './infrastructure/persistence/intake-failures.mysql-reader';
import { PersistenceModule } from './infrastructure/persistence/persistence.module';

/** The OPERATOR's list of email intake failures (#905). Works whether the intake bridge is on or off. */
@Module({
  imports: [PersistenceModule],
  controllers: [IntakeFailuresController],
  providers: [
    GatewayOperatorGuard,
    {
      provide: ListIntakeFailuresUseCase,
      inject: [MYSQL_POOL],
      useFactory: (pool: Pool) =>
        new ListIntakeFailuresUseCase(new IntakeFailuresMysqlReader(pool)),
    },
  ],
})
export class IntakeFailuresModule {}
