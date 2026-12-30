import type { TestingModuleBuilder } from '@nestjs/testing';
import { IntakePoller } from '../../src/infrastructure/intake/intake-poller';
import { LifecycleScheduler } from '../../src/infrastructure/lifecycle/lifecycle-scheduler';
import { AmqpService } from '../../src/infrastructure/messaging/amqp.service';
import { DeadLetterIntake } from '../../src/infrastructure/messaging/dead-letter.intake';
import { DlqMonitor } from '../../src/infrastructure/messaging/dlq-monitor';
import { ScanWorker } from '../../src/infrastructure/messaging/scan-worker';

/**
 * AppModule for the HTTP int-specs: no broker connection, no scan worker, no
 * DLQ check, no lifecycle job and no mail polling, so nothing scans or
 * deletes the test files behind the test's back (it sets READY itself) and
 * no RabbitMQ is needed. Uploads still write their scan job to the outbox,
 * which is what these tests may check.
 */
export function withoutBroker(
  builder: TestingModuleBuilder,
): TestingModuleBuilder {
  return builder
    .overrideProvider(AmqpService)
    .useValue({})
    .overrideProvider(ScanWorker)
    .useValue({})
    .overrideProvider(DeadLetterIntake)
    .useValue({})
    .overrideProvider(DlqMonitor)
    .useValue({})
    .overrideProvider(LifecycleScheduler)
    .useValue({})
    .overrideProvider(IntakePoller)
    .useValue({});
}
