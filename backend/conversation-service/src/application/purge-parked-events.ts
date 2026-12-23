import type { Clock, ConversationStore } from './ports';

/** Far longer than contract.created is late, even when it is replayed from its DLQ. */
const RETENTION_MS = 30 * 24 * 60 * 60 * 1000;

/**
 * Drops the lifecycle events parked for contracts that never get a chat: created
 * without organization ids (#980), or before this service ran.
 */
export class PurgeParkedEvents {
  constructor(
    private readonly store: ConversationStore,
    private readonly clock: Clock,
  ) {}

  /** Answers how many were dropped. */
  run(): Promise<number> {
    const before = new Date(this.clock.now().getTime() - RETENTION_MS);
    return this.store.inTransaction((tx) =>
      tx.purgeParkedContractEvents(before),
    );
  }
}
