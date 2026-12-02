import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  countMyUnreadMessages,
  getConversation,
  listConversationMessages,
  listMyConversations,
  markConversationRead,
  openRfqConversation,
  sendConversationMessage,
  type SendMessageInput,
} from "../api/conversations"

export const conversationKeys = {
  all: ["conversations"] as const,
  list: (page: number) => ["conversations", "list", page] as const,
  unread: ["conversations", "unread"] as const,
  detail: (id: string) => ["conversations", "detail", id] as const,
  messages: (id: string) => ["conversations", "messages", id] as const,
}

export function useMyConversations(page = 0) {
  return useQuery({
    queryKey: conversationKeys.list(page),
    queryFn: ({ signal }) => listMyConversations({ page, size: 20 }, signal),
  })
}

export function useUnreadMessageCount(enabled = true) {
  return useQuery({
    queryKey: conversationKeys.unread,
    queryFn: ({ signal }) => countMyUnreadMessages(signal),
    enabled,
  })
}

export function useConversation(conversationId: string) {
  return useQuery({
    queryKey: conversationKeys.detail(conversationId),
    queryFn: ({ signal }) => getConversation(conversationId, signal),
    enabled: conversationId.length > 0,
  })
}

export function useConversationMessages(conversationId: string) {
  return useQuery({
    queryKey: conversationKeys.messages(conversationId),
    queryFn: ({ signal }) =>
      listConversationMessages(conversationId, { limit: 50 }, signal),
    enabled: conversationId.length > 0,
  })
}

export function useOpenRfqConversation() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ rfqId, listingId }: { rfqId: string; listingId: string }) =>
      openRfqConversation(rfqId, listingId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: conversationKeys.all })
    },
  })
}

export function useSendMessage(conversationId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (input: SendMessageInput) =>
      sendConversationMessage(conversationId, input),
    onSuccess: () => {
      void qc.invalidateQueries({
        queryKey: conversationKeys.messages(conversationId),
      })
      void qc.invalidateQueries({
        queryKey: conversationKeys.detail(conversationId),
      })
      void qc.invalidateQueries({ queryKey: conversationKeys.all })
    },
  })
}

export function useMarkConversationRead(conversationId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (lastReadSequence: number) =>
      markConversationRead(conversationId, lastReadSequence),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: conversationKeys.all })
    },
  })
}
