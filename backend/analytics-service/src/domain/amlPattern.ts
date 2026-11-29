/**
 * Structuring scan of AmlPatternScanJob (analytics-service-phase2-design.md §3.5). The three parameters are
 * fixed by the design, derived from the public 500 million VND reporting threshold, so they are constants and
 * not configuration.
 */
export const AML_SCAN = {
  /** Near-threshold band [475 000 000, 500 000 000) VND = [95%, 100%) of the threshold. */
  bandFrom: '475000000.00',
  bandTo: '500000000.00',
  /** At least this many near-threshold contracts of the same buyer-seller pair. */
  minCount: 5,
  /** Lookback of the window, counted back from the scan time. */
  lookbackDays: 90,
} as const;

/** The settled_at range a scan looks at: [start, end). */
export interface ScanWindow {
  start: Date;
  end: Date;
}

/** One buyer-seller pair with at least AML_SCAN.minCount near-threshold contracts settled in the window. */
export interface NearThresholdCluster {
  buyerId: string;
  sellerId: string;
  /** Near-threshold contracts of the pair settled in the window, any order. */
  contractIds: readonly string[];
}

export function scanWindow(scanAt: Date): ScanWindow {
  const start = new Date(scanAt.getTime());
  start.setUTCDate(start.getUTCDate() - AML_SCAN.lookbackDays);
  return { start, end: new Date(scanAt.getTime()) };
}

/**
 * When a cluster is reported (D106): only when it holds at least one contract that was never part of an earlier
 * report of the same pair. The same cluster seen again, or one that only shrank because old contracts left the
 * window, is not reported again; a report still carries the whole current cluster.
 */
export function hasUnreportedContract(contractIds: readonly string[], reportedBefore: ReadonlySet<string>): boolean {
  return contractIds.some((id) => !reportedBefore.has(id));
}

/** Contract ids sorted and without repeats, as they go into the event. */
export function sortedContractIds(cluster: NearThresholdCluster): string[] {
  return [...new Set(cluster.contractIds)].sort();
}
