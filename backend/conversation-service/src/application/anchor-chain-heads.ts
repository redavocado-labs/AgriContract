import type { Clock, ConversationStore } from './ports';

/** CONTRACT conversations anchored per transaction. */
export const ANCHOR_BATCH = 200;

/**
 * Hourly anchoring (design §2.4, D151): for each CONTRACT conversation with
 * messages since its last anchor, conversation.chain_head_recorded goes to
 * the outbox with the contentHash of its last message, which chains every
 * message before it; audit-service records it as CONVERSATION_CHAIN_HEAD.
 * RFQ conversations are never anchored. Returns how many heads it recorded.
 */
export class AnchorChainHeads {
  constructor(
    private readonly store: ConversationStore,
    private readonly clock: Clock,
  ) {}

  async run(): Promise<number> {
    let recorded = 0;
    for (;;) {
      const batch = await this.store.inTransaction(async (tx) => {
        const due = await tx.unanchored(ANCHOR_BATCH);
        const recordedAt = this.clock.now();
        for (const conversation of due) {
          const [head] = await tx.messages(conversation.conversationId, {
            afterSequence: conversation.lastSequence - 1,
            beforeSequence: null,
            limit: 1,
          });
          if (!head) throw new Error('chain head vanished');
          await tx.recordChainHead({
            conversationId: conversation.conversationId,
            contractId: conversation.contractId,
            lastSequence: head.sequence,
            headHash: head.contentHash,
            recordedAt,
          });
        }
        return due.length;
      });
      recorded += batch;
      if (batch < ANCHOR_BATCH) return recorded;
    }
  }
}
