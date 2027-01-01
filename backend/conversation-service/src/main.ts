import { Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { NestFactory } from '@nestjs/core';
import { correlationMiddleware } from '@agricontract/eventing';
import { AppModule } from './app.module';
import type { AppConfig } from './config/env.validation';
import { CorrelationLogger } from './infrastructure/correlation-logger';

async function bootstrap() {
  const app = await NestFactory.create(AppModule, {
    logger: new CorrelationLogger(),
  });
  app.use(correlationMiddleware);
  // Exit once the shutdown hooks are done (node is PID 1 in the container).
  app.enableShutdownHooks([], { useProcessExit: true });
  const port = app
    .get<ConfigService<AppConfig, true>>(ConfigService)
    .get('serverPort', { infer: true });
  await app.listen(port);
  Logger.log(`conversation-service listening on ${port}`, 'Bootstrap');
}

bootstrap().catch((err: unknown) => {
  Logger.error(
    err instanceof Error ? err.message : String(err),
    err instanceof Error ? err.stack : undefined,
    'Bootstrap',
  );
  process.exit(1);
});
