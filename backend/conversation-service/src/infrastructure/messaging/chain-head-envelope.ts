import { createEnvelope, type EventEnvelope } from '@agricontract/eventing';
import type { ChainHead } from '../../application/ports';

export const CONVERSATION_EXCHANGE = 'agricontract.conversation';
export const CHAIN_HEAD_RECORDED = 'conversation.chain_head_recorded';

/** golden-flow-events.yaml conversationChainHeadRecorded (D151). */
export function chainHeadEnvelope(head: ChainHead): EventEnvelope {
  return createEnvelope({
    eventType: CHAIN_HEAD_RECORDED,
    producer: 'conversation-service',
    aggregateId: head.conversationId,
    occurredAt: head.recordedAt,
    payload: {
      conversationId: head.conversationId,
      contractId: head.contractId,
      lastSequence: head.lastSequence,
      headHash: head.headHash,
      recordedAt: head.recordedAt.toISOString(),
    },
  });
}
