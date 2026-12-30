import { STATUS_CODES } from 'node:http';
import { DeadLetterError } from '@agricontract/eventing';
import { InvalidReportQuery, ReportsUnavailable } from '../../application/errors';

/** Shared AgriContract error envelope (docs/contracts/error-catalog.md). */
export interface ErrorEnvelope {
  timestamp: string;
  status: number;
  error: string;
  code: string;
  message: string;
  path: string;
  traceId: string;
}

/** An error that already knows its HTTP response. Only the web layer creates these. */
export class HttpError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = 'HttpError';
  }
}

/** The single place where application errors become HTTP status + wire code; undefined means 500. */
export function toHttpError(err: unknown): HttpError | undefined {
  if (err instanceof HttpError) return err;
  if (err instanceof DeadLetterError) return new HttpError(err.status, err.code, err.message);
  if (err instanceof InvalidReportQuery) return new HttpError(400, 'VALIDATION_ERROR', err.message);
  if (err instanceof ReportsUnavailable) return new HttpError(503, 'SERVICE_UNAVAILABLE', err.message);
  return undefined;
}

export function errorEnvelope(status: number, code: string, message: string, path: string, traceId: string): ErrorEnvelope {
  return { timestamp: new Date().toISOString(), status, error: STATUS_CODES[status] ?? 'Error', code, message, path, traceId };
}
