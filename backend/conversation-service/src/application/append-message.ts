import type { Conversation } from '../domain/conversation';
import {
  GENESIS_HASH,
  sealMessage,
  type MessageContent,
} from '../domain/message';
import type {
  ConversationTx,
  IdGenerator,
  MessagePush,
  StoredMessage,
} from './ports';

export type NewMessage = Omit<
  MessageContent,
  'messageId' | 'conversationId' | 'sequence' | 'createdAt'
>;

/**
 * Who is pushed a message: the buyer always; the seller once the
 * conversation is visible to it (an introduction stays the buyer's, §2.2).
 */
export const audienceOf = (conversation: Conversation): string[] =>
  conversation.sellerVisible
    ? [conversation.buyerOrganizationId, conversation.sellerOrganizationId]
    : [conversation.buyerOrganizationId];

/**
 * Appends a message to a conversation whose row the transaction has locked:
 * the next sequence, the hash chained to the message before it, and the
 * conversation's last sequence. Updates `conversation` in place, so several
 * messages can be appended in one transaction. The push is returned, to be
 * sent once the transaction has committed.
 */
export async function appendMessage(
  tx: ConversationTx,
  ids: IdGenerator,
  conversation: Conversation,
  message: NewMessage,
  now: Date,
  idempotency: { key: string; requestHash: string } | null = null,
): Promise<{ message: StoredMessage; push: MessagePush }> {
  const sequence = conversation.lastSequence + 1;
  let prevHash = GENESIS_HASH;
  if (conversation.lastSequence > 0) {
    const previous = await tx.findMessage(
      conversation.conversationId,
      conversation.lastSequence,
    );
    if (previous === null) {
      throw new Error(
        `Conversation ${conversation.conversationId}: message ${conversation.lastSequence} is missing`,
      );
    }
    prevHash = previous.contentHash;
  }

  const sealed = sealMessage(
    {
      ...message,
      messageId: ids.newId(),
      conversationId: conversation.conversationId,
      sequence,
      createdAt: now,
    },
    prevHash,
  );
  const stored: StoredMessage = {
    ...sealed,
    idempotencyKey: idempotency?.key ?? null,
    requestHash: idempotency?.requestHash ?? null,
  };
  await tx.insertMessage(stored);
  await tx.updateConversation(
    conversation.conversationId,
    { lastSequence: sequence, lastMessageAt: now },
    now,
  );
  conversation.lastSequence = sequence;
  conversation.lastMessageAt = now;

  return {
    message: stored,
    push: {
      conversationId: conversation.conversationId,
      messageId: stored.messageId,
      sequence,
      audience: audienceOf(conversation),
    },
  };
}
