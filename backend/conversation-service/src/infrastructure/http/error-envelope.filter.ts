import {
  Catch,
  HttpException,
  Logger,
  type ArgumentsHost,
  type ExceptionFilter,
} from '@nestjs/common';
import { DeadLetterError } from '@agricontract/eventing';
import { randomUUID } from 'node:crypto';
import type { Request, Response } from 'express';
import { ConversationError } from '../../application/errors';
import { GatewayIdentityError } from './auth';

/** ErrorEnvelope of golden-flow-api.yaml / docs/contracts/error-catalog.md. */
export interface ErrorEnvelope {
  timestamp: string;
  status: number;
  error: string;
  code: string;
  message: string;
  path: string;
  traceId: string;
}

const REASON: Record<number, string> = {
  400: 'Bad Request',
  401: 'Unauthorized',
  403: 'Forbidden',
  404: 'Not Found',
  405: 'Method Not Allowed',
  409: 'Conflict',
  413: 'Payload Too Large',
  415: 'Unsupported Media Type',
  500: 'Internal Server Error',
  503: 'Service Unavailable',
};

/**
 * Every error becomes an ErrorEnvelope. Messages are fixed texts or ids: an
 * unknown error is logged with the traceId and answered with a fixed text,
 * so message content never reaches a response or a log line through here.
 */
@Catch()
export class ErrorEnvelopeFilter implements ExceptionFilter {
  private readonly logger = new Logger('ConversationApi');

  catch(exception: unknown, host: ArgumentsHost): void {
    const http = host.switchToHttp();
    const req = http.getRequest<Request>();
    const res = http.getResponse<Response>();
    // The gateway's id, as in the Java services; an internal call may come without one.
    const traceId = req.get('X-Correlation-Id')?.trim() || randomUUID();
    const { status, code, message } = map(exception);

    const line = `${req.method} ${req.path} -> ${status} ${code} [traceId ${traceId}]`;
    if (status >= 500) {
      this.logger.error(
        `${line}: ${exception instanceof Error ? exception.message : String(exception)}`,
      );
    } else if (status !== 404) {
      this.logger.warn(`${line}: ${message}`);
    }

    const body: ErrorEnvelope = {
      timestamp: new Date().toISOString(),
      status,
      error: REASON[status] ?? 'Error',
      code,
      message,
      path: req.path,
      traceId,
    };
    res.status(status).json(body);
  }
}

function map(exception: unknown): {
  status: number;
  code: string;
  message: string;
} {
  if (
    exception instanceof ConversationError ||
    exception instanceof DeadLetterError
  ) {
    return {
      status: exception.status,
      code: exception.code,
      message: exception.message,
    };
  }
  if (exception instanceof GatewayIdentityError) {
    return { status: 401, code: 'UNAUTHORIZED', message: exception.message };
  }
  if (exception instanceof HttpException) {
    const status = exception.getStatus();
    // Body-parser errors (malformed JSON, too large) and unknown routes.
    return {
      status,
      code:
        status === 404
          ? 'NOT_FOUND'
          : status === 400
            ? 'VALIDATION_ERROR'
            : (REASON[status] ?? 'ERROR').toUpperCase().replace(/ /g, '_'),
      message:
        status === 400
          ? 'Request body is not valid JSON'
          : (REASON[status] ?? 'Error'),
    };
  }
  return {
    status: 500,
    code: 'INTERNAL_ERROR',
    message: 'Unexpected error',
  };
}
