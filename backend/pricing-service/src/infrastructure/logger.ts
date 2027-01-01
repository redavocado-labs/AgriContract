import { currentCorrelationId } from '@agricontract/eventing';
import type { Logger } from '../application/port';

/** One JSON line per log call, like the other Node services. */
export const jsonLogger: Logger = {
  info: (m, meta) => console.info(JSON.stringify({ level: 'info', msg: m, correlationId: currentCorrelationId(), ...meta })),
  warn: (m, meta) => console.warn(JSON.stringify({ level: 'warn', msg: m, correlationId: currentCorrelationId(), ...meta })),
  error: (m, meta) => console.error(JSON.stringify({ level: 'error', msg: m, correlationId: currentCorrelationId(), ...meta })),
};
