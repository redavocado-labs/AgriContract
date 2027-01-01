import assert from 'node:assert/strict';
import { runWithCorrelationId } from '@agricontract/eventing';
import { jsonLogger } from '../src/infrastructure/logger';

const ID = '5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10';

describe('jsonLogger', () => {
  afterEach(() => jest.restoreAllMocks());

  it('puts the correlationId on every line written while handling a request or message, and none outside (D185)', () => {
    const lines: unknown[] = [];
    for (const level of ['info', 'warn', 'error'] as const) {
      jest.spyOn(console, level).mockImplementation((...args: unknown[]) => void lines.push(JSON.parse(String(args[0]))));
    }

    runWithCorrelationId(ID, () => {
      jsonLogger.info('a');
      jsonLogger.warn('b', { path: '/x' });
      jsonLogger.error('c');
    });
    jsonLogger.info('d');

    assert.equal(
      JSON.stringify(lines),
      JSON.stringify([
        { level: 'info', msg: 'a', correlationId: ID },
        { level: 'warn', msg: 'b', correlationId: ID, path: '/x' },
        { level: 'error', msg: 'c', correlationId: ID },
        { level: 'info', msg: 'd' },
      ]),
    );
  });
});
