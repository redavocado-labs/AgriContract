import { Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { Server } from 'node:http';
import { NestFactory } from '@nestjs/core';
import { correlationMiddleware } from '@agricontract/eventing';
import { AppModule } from './app.module';
import { APP_OPTIONS } from './app.options';
import type { AppConfig } from './config/env.validation';
import { CorrelationLogger } from './infrastructure/logging/correlation-logger';
import { NotificationSocketServer } from './infrastructure/push/notification-socket.server';

async function bootstrap() {
  const app = await NestFactory.create(AppModule, {
    ...APP_OPTIONS,
    logger: new CorrelationLogger(),
  });
  app.use(correlationMiddleware);
  // Exit once the shutdown hooks are done. Nest's default re-raises the signal,
  // which the kernel ignores for PID 1 (node in the container): the process then
  // kept running a message still in flight after the drain timeout, against a
  // closed channel and pool, until SIGKILL.
  app.enableShutdownHooks([], { useProcessExit: true });
  const port = app
    .get<ConfigService<AppConfig, true>>(ConfigService)
    .get('serverPort', { infer: true });
  // subscribeNotificationPushes (D147): same port as HTTP.
  app.get(NotificationSocketServer).attach(app.getHttpServer() as Server);
  await app.listen(port);
  Logger.log(`notification-service listening on ${port}`, 'Bootstrap');
}

bootstrap().catch((err: unknown) => {
  Logger.error(
    err instanceof Error ? err.message : String(err),
    err instanceof Error ? err.stack : undefined,
    'Bootstrap',
  );
  process.exit(1);
});
