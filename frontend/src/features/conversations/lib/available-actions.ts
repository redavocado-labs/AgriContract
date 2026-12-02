import type { Conversation } from "../api/conversations"

export interface ConversationAvailableActions {
  canSendMessage: boolean
  isReadOnly: boolean
  showRfqUpdatedBanner: boolean
  waitingForBuyerFirstReply: boolean
}

/**
 * Rule R-07: centralizes permissions and state banners for a conversation (D131).
 */
export function getConversationAvailableActions(
  conversation: Conversation
): ConversationAvailableActions {
  const isReadOnly = conversation.status === "READ_ONLY"
  return {
    canSendMessage: !isReadOnly,
    isReadOnly,
    showRfqUpdatedBanner: Boolean(conversation.rfqUpdatedSinceLastRead),
    waitingForBuyerFirstReply: !conversation.sellerVisible,
  }
}
