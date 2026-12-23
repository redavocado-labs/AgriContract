import type { ScanResult } from '../application/usecase/scanAmlPatterns';
import { PeriodicJob, type PeriodicJobOptions } from './periodicJob';

/** What the scheduler runs: the ScanAmlPatterns use case. */
export interface AmlScan {
  run(scanAt: Date): Promise<ScanResult>;
}

/**
 * Scheduler of AmlPatternScanJob (design §3.5). After a failed run nothing was published (one transaction), and the
 * next run finds the pattern again because it is still there.
 */
export class AmlScanJob extends PeriodicJob {
  constructor(scan: AmlScan, options: PeriodicJobOptions) {
    super(
      'AML pattern scan',
      async (scanAt) => {
        const result = await scan.run(scanAt);
        return {
          windowStart: result.window.start.toISOString(),
          windowEnd: result.window.end.toISOString(),
          clusters: result.clusters,
          published: result.published,
        };
      },
      options,
    );
  }
}
