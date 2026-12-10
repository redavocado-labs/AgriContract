import {
  createEnvelope,
  deriveEnvelope,
  type EventEnvelope,
} from '@agricontract/eventing';
import { PRODUCER, type FileEvent } from '../../application/file-events';

/**
 * The envelope of an event a use case reported (#874): a derived event takes
 * its causationId and correlationId from its cause, a root event starts its own.
 */
export function fileEnvelope({ cause, ...event }: FileEvent): EventEnvelope {
  const input = { ...event, producer: PRODUCER };
  return cause ? deriveEnvelope(cause, input) : createEnvelope(input);
}
