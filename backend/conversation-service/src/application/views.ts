import { BINDING_NOTICE, type Conversation } from '../domain/conversation';
import type { Message } from '../domain/message';
import type { RfqSummary } from './ports';

/** ConversationResponse of supplementary-services-api.yaml. */
export interface ConversationView {
  conversationId: string;
  buyerOrganizationId: string;
  sellerOrganizationId: string;
  origin: Conversation['origin'];
  rfqId: string | null;
  rfqSummary: RfqSummary | null;
  rfqUpdatedSinceLastRead: boolean;
  contractIds: string[];
  status: Conversation['status'];
  sellerVisible: boolean;
  lastMessageAt: string | null;
  unread: number;
  bindingNotice: typeof BINDING_NOTICE;
}

export function conversationView(
  conversation: Conversation,
  extra: {
    contractIds: string[];
    unread: number;
    rfqUpdatedSinceLastRead: boolean;
    rfqSummary?: RfqSummary | null;
  },
): ConversationView {
  return {
    conversationId: conversation.conversationId,
    buyerOrganizationId: conversation.buyerOrganizationId,
    sellerOrganizationId: conversation.sellerOrganizationId,
    origin: conversation.origin,
    rfqId: conversation.rfqId,
    rfqSummary: extra.rfqSummary ?? null,
    rfqUpdatedSinceLastRead: extra.rfqUpdatedSinceLastRead,
    contractIds: extra.contractIds,
    status: conversation.status,
    sellerVisible: conversation.sellerVisible,
    lastMessageAt: conversation.lastMessageAt?.toISOString() ?? null,
    unread: extra.unread,
    bindingNotice: BINDING_NOTICE,
  };
}

/** ConversationMessage of supplementary-services-api.yaml. */
export interface MessageView {
  messageId: string;
  conversationId: string;
  sequence: number;
  type: Message['type'];
  senderUserId: string | null;
  senderOrganizationId: string | null;
  text: string | null;
  listingId: string | null;
  rfqVersion: number | null;
  matchScore: number | null;
  systemEvent: Message['systemEvent'];
  contractId: string | null;
  contentHash: string;
  createdAt: string;
}

export function messageView(message: Message): MessageView {
  return {
    messageId: message.messageId,
    conversationId: message.conversationId,
    sequence: message.sequence,
    type: message.type,
    senderUserId: message.senderUserId,
    senderOrganizationId: message.senderOrganizationId,
    text: message.text,
    listingId: message.listingId,
    rfqVersion: message.rfqVersion,
    // "AUTO_INTRODUCTION only, rounded for display": one decimal, as displayScore.
    matchScore:
      message.matchScore === null
        ? null
        : Math.round(Number(message.matchScore) * 10) / 10,
    systemEvent: message.systemEvent,
    contractId: message.contractId,
    contentHash: message.contentHash,
    createdAt: message.createdAt.toISOString(),
  };
}
