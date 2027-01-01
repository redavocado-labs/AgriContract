import { ConsoleLogger } from '@nestjs/common';
import { currentCorrelationId } from '@agricontract/eventing';

/** Nest's console logger with the id of the request or message being handled on each line (D185). */
export class CorrelationLogger extends ConsoleLogger {
  protected override formatContext(context: string): string {
    const id = currentCorrelationId();
    return `${id ? `[${id}] ` : ''}${super.formatContext(context)}`;
  }
}
