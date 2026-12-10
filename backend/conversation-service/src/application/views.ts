import { BINDING_NOTICE, type Conversation } from '../domain/conversation';
import type { Message, SystemEvent } from '../domain/message';
import type { RfqSummary } from './ports';

/** ConversationResponse of supplementary-services-api.yaml. */
export interface ConversationView {
  conversationId: string;
  buyerOrganizationId: string;
  sellerOrganizationId: string;
  kind: Conversation['kind'];
  rfqId: string | null;
  rfqSummary: RfqSummary | null;
  rfqUpdatedSinceLastRead: boolean;
  contractId: string | null;
  lastMessagePreview: string | null;
  status: Conversation['status'];
  sellerVisible: boolean;
  lastMessageAt: string | null;
  unread: number;
  bindingNotice: typeof BINDING_NOTICE;
}

export function conversationView(
  conversation: Conversation,
  extra: {
    contractId: string | null;
    lastMessage: Message | null;
    unread: number;
    rfqUpdatedSinceLastRead: boolean;
    rfqSummary?: RfqSummary | null;
  },
): ConversationView {
  return {
    conversationId: conversation.conversationId,
    buyerOrganizationId: conversation.buyerOrganizationId,
    sellerOrganizationId: conversation.sellerOrganizationId,
    kind: conversation.kind,
    rfqId: conversation.rfqId,
    rfqSummary: extra.rfqSummary ?? null,
    rfqUpdatedSinceLastRead: extra.rfqUpdatedSinceLastRead,
    contractId: extra.contractId,
    lastMessagePreview: extra.lastMessage && previewOf(extra.lastMessage),
    status: conversation.status,
    sellerVisible: conversation.sellerVisible,
    lastMessageAt: conversation.lastMessageAt?.toISOString() ?? null,
    unread: extra.unread,
    bindingNotice: BINDING_NOTICE,
  };
}

/** The chat's own labels (frontend conversations/lib/presentation.ts), so the list and the thread agree. */
const SYSTEM_EVENT_LABELS: Record<SystemEvent, string> = {
  RFQ_UPDATED: 'Bên mua đã cập nhật yêu cầu báo giá',
  OFFER_SENT: 'Đã gửi đề nghị hợp đồng mới',
  CONTRACT_SIGNED: 'Hai bên đã ký hợp đồng',
  CONTRACT_ACTIVATED: 'Hợp đồng đã kích hoạt (đã khoá cọc)',
  OFFER_WITHDRAWN: 'Đề nghị hợp đồng đã được rút',
  CONTRACT_TERMINATED: 'Hợp đồng đã chấm dứt',
  CONTRACT_SETTLED: 'Hợp đồng đã hoàn tất',
  TERMS_CHANGED: 'Điều khoản hợp đồng vừa được chỉnh sửa',
};

/** ConversationResponse.lastMessagePreview: at most 120 characters. */
export const PREVIEW_LENGTH = 120;

/**
 * lastMessagePreview: the first 120 characters (code points) of a TEXT
 * message, otherwise the label the chat shows for the message.
 */
export function previewOf(message: Message): string {
  switch (message.type) {
    case 'TEXT':
      return [...(message.text ?? '')].slice(0, PREVIEW_LENGTH).join('');
    case 'LISTING_CARD':
      return 'Thẻ nguồn hàng đính kèm';
    case 'AUTO_INTRODUCTION':
      return 'Gợi ý tự động từ hệ thống';
    case 'SYSTEM':
      return message.systemEvent === null
        ? 'Thông báo hệ thống'
        : SYSTEM_EVENT_LABELS[message.systemEvent];
  }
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
