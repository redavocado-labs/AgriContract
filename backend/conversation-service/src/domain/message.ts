import { createHash } from 'node:crypto';

/**
 * Messages are evidence (D131, design §2.4): never edited or deleted. Each
 * one has a contentHash over its content and the contentHash of the message
 * before it in the conversation (prevHash), so inserting, changing or
 * removing a message breaks the chain.
 */

export const MESSAGE_TYPES = [
  'TEXT',
  'LISTING_CARD',
  'AUTO_INTRODUCTION',
  'SYSTEM',
] as const;
export type MessageType = (typeof MESSAGE_TYPES)[number];

export const SYSTEM_EVENTS = [
  'RFQ_UPDATED',
  'OFFER_SENT',
  'CONTRACT_SIGNED',
  'CONTRACT_ACTIVATED',
  'OFFER_WITHDRAWN',
  'CONTRACT_TERMINATED',
  'CONTRACT_SETTLED',
  'TERMS_CHANGED',
] as const;
export type SystemEvent = (typeof SYSTEM_EVENTS)[number];

/** SendMessageRequest: text of a TEXT message. */
export const MAX_TEXT_LENGTH = 4000;

/** prevHash of the first message of a conversation. */
export const GENESIS_HASH = '0'.repeat(64);

/** Format version of the hashed content; a change of fields is a new version. */
export const HASH_VERSION = 'conversation-message/v1';

export interface MessageContent {
  messageId: string;
  conversationId: string;
  sequence: number;
  type: MessageType;
  senderUserId: string | null;
  senderOrganizationId: string | null;
  text: string | null;
  listingId: string | null;
  systemEvent: SystemEvent | null;
  contractId: string | null;
  rfqVersion: number | null;
  /** AUTO_INTRODUCTION: the score of rfq.listing_introduced, as sent. */
  matchScore: string | null;
  createdAt: Date;
}

export interface Message extends MessageContent {
  contentHash: string;
  prevHash: string;
}

/**
 * SHA-256 (hex) of a JSON array with the fields in a fixed order: the same
 * content always gives the same hash, whatever the platform or key order.
 */
export function contentHash(content: MessageContent, prevHash: string): string {
  const canonical = JSON.stringify([
    HASH_VERSION,
    content.messageId,
    content.conversationId,
    content.sequence,
    content.type,
    content.senderUserId,
    content.senderOrganizationId,
    content.text,
    content.listingId,
    content.systemEvent,
    content.contractId,
    content.rfqVersion,
    content.matchScore,
    content.createdAt.toISOString(),
    prevHash,
  ]);
  return createHash('sha256').update(canonical, 'utf8').digest('hex');
}

/** Seals a message after the last one of its conversation (`prevHash` = its contentHash). */
export function sealMessage(
  content: MessageContent,
  prevHash: string,
): Message {
  return { ...content, prevHash, contentHash: contentHash(content, prevHash) };
}

/**
 * The first sequence at which a conversation's messages, in sequence order
 * from 1, break the chain; null when the chain holds.
 */
export function firstBrokenSequence(
  messages: readonly Message[],
): number | null {
  let prev = GENESIS_HASH;
  let expected = 1;
  for (const message of messages) {
    if (
      message.sequence !== expected ||
      message.prevHash !== prev ||
      message.contentHash !== contentHash(message, prev)
    ) {
      return expected;
    }
    prev = message.contentHash;
    expected += 1;
  }
  return null;
}
