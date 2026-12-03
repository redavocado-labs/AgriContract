import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { APP_FILTER } from '@nestjs/core';
import { ScheduleModule } from '@nestjs/schedule';
import { validate } from './config/env.validation';
import { ConversationModule } from './conversation.module';
import { HealthModule } from './infrastructure/health/health.module';
import { ErrorEnvelopeFilter } from './infrastructure/http/error-envelope.filter';

@Module({
  imports: [
    // Environment variables only: no .env file.
    ConfigModule.forRoot({ isGlobal: true, ignoreEnvFile: true, validate }),
    ScheduleModule.forRoot(),
    HealthModule,
    ConversationModule,
  ],
  providers: [{ provide: APP_FILTER, useClass: ErrorEnvelopeFilter }],
})
export class AppModule {}
