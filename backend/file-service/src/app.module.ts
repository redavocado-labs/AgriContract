import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { validate } from './config/env.validation';
import { FileByIdModule } from './file-by-id.module';
import { EmailIntakeModule } from './email-intake.module';
import { FileLifecycleModule } from './file-lifecycle.module';
import { HealthModule } from './infrastructure/health/health';
import { IntakeFailuresModule } from './intake-failures.module';
import { PersistenceModule } from './infrastructure/persistence/persistence.module';
import { StorageModule } from './infrastructure/storage/storage.module';
import { StoreFileModule } from './store-file.module';
import { StoreOnBehalfOfModule } from './store-on-behalf-of.module';
import { StoreSystemGeneratedModule } from './store-system-generated.module';
import { VirusScanModule } from './virus-scan.module';

@Module({
  imports: [
    // Environment variables only, like the other services: no .env file.
    ConfigModule.forRoot({ isGlobal: true, ignoreEnvFile: true, validate }),
    PersistenceModule,
    StorageModule,
    HealthModule,
    StoreFileModule,
    StoreOnBehalfOfModule,
    StoreSystemGeneratedModule,
    FileByIdModule,
    VirusScanModule,
    FileLifecycleModule,
    EmailIntakeModule,
    IntakeFailuresModule,
  ],
})
export class AppModule {}
