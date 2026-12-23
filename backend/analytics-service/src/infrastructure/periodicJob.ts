import type { Logger } from '@agricontract/eventing';

export interface PeriodicJobOptions {
  intervalMs: number;
  logger: Logger;
  now?: () => Date;
}

/**
 * Runs a use case once at start-up, then every interval. A run still going is never overlapped by the next tick. A
 * failed run is logged and the next tick tries again.
 */
export class PeriodicJob {
  private timer: NodeJS.Timeout | undefined;
  private inFlight: Promise<void> | undefined;
  private running = false;

  /** `run` returns what the completion log line says. */
  constructor(
    private readonly name: string,
    private readonly run: (now: Date) => Promise<Record<string, unknown>>,
    private readonly options: PeriodicJobOptions,
  ) {}

  start(): void {
    if (this.running) return;
    this.running = true;
    void this.tick();
    this.timer = setInterval(() => void this.tick(), this.options.intervalMs);
    this.timer.unref?.();
  }

  /** Stops scheduling and waits for the run in progress. */
  async stop(): Promise<void> {
    this.running = false;
    if (this.timer) clearInterval(this.timer);
    await this.inFlight;
  }

  /** One run unless one is already going. Never throws. */
  tick(): Promise<void> {
    if (this.inFlight) return this.inFlight;
    this.inFlight = this.runOnce().finally(() => {
      this.inFlight = undefined;
    });
    return this.inFlight;
  }

  private async runOnce(): Promise<void> {
    const { logger } = this.options;
    try {
      logger.info(`${this.name} completed`, await this.run(this.options.now?.() ?? new Date()));
    } catch (err) {
      logger.error(`${this.name} failed; it runs again at the next interval`, {
        error: err instanceof Error ? err.message : String(err),
      });
    }
  }
}
