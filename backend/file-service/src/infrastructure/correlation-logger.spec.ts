import { Logger } from '@nestjs/common';
import { runWithCorrelationId } from '@agricontract/eventing';
import { CorrelationLogger } from './correlation-logger';

const ID = '5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10';

describe('CorrelationLogger', () => {
  afterEach(() => {
    Logger.overrideLogger(['log', 'warn', 'error', 'debug', 'verbose']);
    jest.restoreAllMocks();
  });

  it('puts the id of the request or message on every line of a Nest Logger, and none outside one', () => {
    const lines: string[] = [];
    for (const stream of [process.stdout, process.stderr]) {
      jest.spyOn(stream, 'write').mockImplementation((line) => {
        lines.push(String(line));
        return true;
      });
    }
    Logger.overrideLogger(new CorrelationLogger());
    const logger = new Logger('Scan');

    runWithCorrelationId(ID, () => {
      logger.warn('inside');
      logger.error('failed');
    });
    logger.log('outside');

    expect(lines).toHaveLength(3);
    expect(lines[0]).toContain(`[${ID}] `);
    expect(lines[0]).toContain('inside');
    expect(lines[1]).toContain(`[${ID}] `);
    expect(lines[2]).toContain('outside');
    expect(lines[2]).not.toContain(ID);
  });
});
