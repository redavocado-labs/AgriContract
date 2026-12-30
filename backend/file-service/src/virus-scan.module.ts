import { Logger, Module } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  MysqlOutboxStore,
  MysqlTransactionRunner,
  OutboxPoller,
} from '@agricontract/eventing';
import { connect } from 'amqplib';
import type { Pool } from 'mysql2/promise';
import { FILES_EXCHANGE } from './application/file-events';
import {
  FILE_REPOSITORY,
  type FileRepository,
} from './application/ports/file.repository';
import {
  OBJECT_STORAGE,
  type ObjectStoragePort,
} from './application/ports/object-storage.port';
import {
  VIRUS_SCANNER,
  type VirusScannerPort,
} from './application/ports/virus-scanner.port';
import { ScanFileUseCase } from './application/scan-file.use-case';
import type { AppConfig } from './config/env.validation';
import { DeadLettersController } from './infrastructure/http/dead-letters.controller';
import {
  AMQP_CONNECT,
  AmqpService,
} from './infrastructure/messaging/amqp.service';
import { DeadLetterIntake } from './infrastructure/messaging/dead-letter.intake';
import { DlqMonitor } from './infrastructure/messaging/dlq-monitor';
import { ConfirmChannelPublisher } from './infrastructure/messaging/confirm-channel-publisher';
import { eventingLogger } from './infrastructure/messaging/eventing-logger';
import {
  FILES_OUTBOX_POLLER,
  ScanWorker,
  VIRUS_SCAN_CONSUMER,
} from './infrastructure/messaging/scan-worker';
import { VirusScanConsumer } from './infrastructure/messaging/virus-scan.consumer';
import { MYSQL_POOL } from './infrastructure/persistence/mysql.provider';
import { PersistenceModule } from './infrastructure/persistence/persistence.module';
import { ClamdScanner } from './infrastructure/scan/clamd-scanner';
import { StorageModule } from './infrastructure/storage/storage.module';

/** A hung clamd fails the scan (and so the attempt) after this much silence. */
const CLAMD_TIMEOUT_MS = 60_000;

/**
 * The async pipeline of file-service-phase2-design.md §4 for DIRECT_UPLOAD
 * (#131): outbox → agricontract.files → file-service.virus-scan → clamd →
 * READY / FAILED + file.ready / file.failed, and the dead letters of that
 * queue with the check that warns while some wait.
 */
@Module({
  imports: [PersistenceModule, StorageModule],
  controllers: [DeadLettersController],
  providers: [
    { provide: AMQP_CONNECT, useValue: connect },
    AmqpService,
    {
      provide: VIRUS_SCANNER,
      inject: [ConfigService],
      useFactory: (config: ConfigService<AppConfig, true>) =>
        new ClamdScanner({
          ...config.get('clamav', { infer: true }),
          timeoutMs: CLAMD_TIMEOUT_MS,
        }),
    },
    {
      provide: ScanFileUseCase,
      inject: [OBJECT_STORAGE, FILE_REPOSITORY, VIRUS_SCANNER, ConfigService],
      useFactory: (
        storage: ObjectStoragePort,
        files: FileRepository,
        scanner: VirusScannerPort,
        config: ConfigService<AppConfig, true>,
      ) =>
        new ScanFileUseCase(
          storage,
          files,
          scanner,
          new Logger(ScanFileUseCase.name),
          config.get('intakeAddress', { infer: true }),
        ),
    },
    ConfirmChannelPublisher,
    {
      provide: FILES_OUTBOX_POLLER,
      inject: [MYSQL_POOL, ConfirmChannelPublisher],
      useFactory: (pool: Pool, publisher: ConfirmChannelPublisher) =>
        new OutboxPoller({
          store: new MysqlOutboxStore(),
          transactions: new MysqlTransactionRunner(pool),
          publisher,
          exchange: FILES_EXCHANGE,
          logger: eventingLogger('Outbox'),
        }),
    },
    {
      provide: VIRUS_SCAN_CONSUMER,
      inject: [ScanFileUseCase],
      useFactory: (scan: ScanFileUseCase) => new VirusScanConsumer(scan),
    },
    ScanWorker,
    DeadLetterIntake,
    DlqMonitor,
  ],
})
export class VirusScanModule {}
