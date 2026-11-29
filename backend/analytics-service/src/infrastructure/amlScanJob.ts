import type { Logger } from '@agricontract/eventing';
import type { ScanResult } from '../application/usecase/scanAmlPatterns';

/** What the scheduler runs: the ScanAmlPatterns use case. */
export interface AmlScan {
  run(scanAt: Date): Promise<ScanResult>;
}

export interface AmlScanJobOptions {
  intervalMs: number;
  logger: Logger;
  now?: () => Date;
}

/**
 * Scheduler of AmlPatternScanJob (design §3.5), separate from any other job: runs once at start-up, then every
 * interval. A run still going is never overlapped by the next tick. A failed run is logged and the next tick
 * tries again: nothing was published (one transaction), and the pattern is found again because it is still there.
 */
export class AmlScanJob {
  private timer: NodeJS.Timeout | undefined;
  private inFlight: Promise<void> | undefined;
  private running = false;

  constructor(
    private readonly scan: AmlScan,
    private readonly options: AmlScanJobOptions,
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
      const result = await this.scan.run(this.options.now?.() ?? new Date());
      logger.info('AML pattern scan completed', {
        windowStart: result.window.start.toISOString(),
        windowEnd: result.window.end.toISOString(),
        clusters: result.clusters,
        published: result.published,
      });
    } catch (err) {
      logger.error('AML pattern scan failed; it runs again at the next interval', {
        error: err instanceof Error ? err.message : String(err),
      });
    }
  }
}
