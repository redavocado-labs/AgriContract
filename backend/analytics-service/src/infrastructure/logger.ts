import { currentCorrelationId, type Logger } from '@agricontract/eventing';

/** One JSON line per log entry on stdout/stderr; debug is dropped. */
export const jsonLogger: Logger = {
  debug: () => {},
  info: (m, meta) => console.info(JSON.stringify({ level: 'info', msg: m, correlationId: currentCorrelationId(), ...meta })),
  warn: (m, meta) => console.warn(JSON.stringify({ level: 'warn', msg: m, correlationId: currentCorrelationId(), ...meta })),
  error: (m, meta) => console.error(JSON.stringify({ level: 'error', msg: m, correlationId: currentCorrelationId(), ...meta })),
};
