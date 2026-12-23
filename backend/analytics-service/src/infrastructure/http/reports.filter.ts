import { ArgumentsHost, Catch, Inject, type ExceptionFilter } from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import type { IncomingMessage, ServerResponse } from 'node:http';
import type { Logger } from '@agricontract/eventing';
import { LOGGER } from '../nest/tokens';
import { errorEnvelope, toHttpError } from './errors';

/**
 * Every error of the report endpoints leaves as the shared error envelope: known errors with their status,
 * anything else as a 500 that never leaks the cause.
 */
@Catch()
export class ReportsErrorFilter implements ExceptionFilter {
  constructor(@Inject(LOGGER) private readonly logger: Logger) {}

  catch(exception: unknown, host: ArgumentsHost): void {
    const http = host.switchToHttp();
    const req = http.getRequest<IncomingMessage>();
    const res = http.getResponse<ServerResponse>();
    const path = (req.url ?? '/').split('?')[0] ?? '/';
    // The gateway's id, as in the Java services; an internal call may come without one.
    const header = req.headers['x-correlation-id'];
    const traceId = (Array.isArray(header) ? header[0] : header)?.trim() || randomUUID();
    const known = toHttpError(exception);
    if (!known) {
      this.logger.error('Unhandled report error', { path, traceId, error: exception instanceof Error ? exception.message : String(exception) });
    }
    const status = known?.status ?? 500;
    const body = known
      ? errorEnvelope(status, known.code, known.message, path, traceId)
      : errorEnvelope(500, 'INTERNAL_ERROR', 'Unexpected server error', path, traceId);
    const payload = JSON.stringify(body);
    res.writeHead(status, {
      'Content-Type': 'application/json; charset=utf-8',
      'Content-Length': Buffer.byteLength(payload),
      'X-Trace-Id': traceId,
    });
    res.end(payload);
  }
}
