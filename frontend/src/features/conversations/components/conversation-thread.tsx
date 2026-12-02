import { useEffect, useState } from "react"
import { Link } from "react-router-dom"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  listConversationMessages,
  type Conversation,
  type ConversationMessage,
} from "../api/conversations"
import {
  useMarkConversationRead,
  useSendMessage,
} from "../hooks/use-conversations"
import { getConversationAvailableActions } from "../lib/available-actions"
import { conversationOriginLabel, systemEventLabel } from "../lib/presentation"

interface ConversationThreadProps {
  conversation: Conversation
  messages: ConversationMessage[]
  viewerIsBuyer: boolean
}

export function ConversationThread({
  conversation,
  messages,
  viewerIsBuyer,
}: ConversationThreadProps) {
  const { userId } = useAuthStore()
  const [draft, setDraft] = useState("")
  const [olderMessages, setOlderMessages] = useState<ConversationMessage[]>([])
  const [loadingOlder, setLoadingOlder] = useState(false)

  const actions = getConversationAvailableActions(conversation)
  const sendMutation = useSendMessage(conversation.conversationId)
  const markReadMutation = useMarkConversationRead(conversation.conversationId)

  const allMessages = [...olderMessages, ...messages]
  const earliestSequence = allMessages[0]?.sequence ?? 1
  const latestSequence = allMessages[allMessages.length - 1]?.sequence ?? 0

  useEffect(() => {
    setOlderMessages([])
  }, [conversation.conversationId])

  useEffect(() => {
    if (conversation.unread > 0 && latestSequence > 0) {
      markReadMutation.mutate(latestSequence)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [conversation.conversationId, conversation.unread, latestSequence])

  async function handleLoadOlder() {
    if (earliestSequence <= 1 || loadingOlder) return
    setLoadingOlder(true)
    try {
      const batch = await listConversationMessages(
        conversation.conversationId,
        { beforeSequence: earliestSequence, limit: 30 }
      )
      setOlderMessages((prev) => [...batch, ...prev])
    } finally {
      setLoadingOlder(false)
    }
  }

  async function handleSend(event: React.FormEvent) {
    event.preventDefault()
    const trimmed = draft.trim()
    if (!trimmed || !actions.canSendMessage) return
    try {
      await sendMutation.mutateAsync({ type: "TEXT", text: trimmed })
      setDraft("")
    } catch {
      /* Error shown below composer */
    }
  }

  const partnerName = viewerIsBuyer
    ? conversation.sellerOrganizationName ?? "Tổ chức bên bán"
    : conversation.buyerOrganizationName ?? "Tổ chức bên mua"

  return (
    <section className="flex flex-col overflow-hidden rounded-lg border border-border bg-surface">
      {/* Header */}
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-border-soft px-5 py-4">
        <div className="space-y-0.5">
          <h2 className="text-h2 font-bold text-text-primary">{partnerName}</h2>
          <p className="text-caption text-text-secondary">
            {conversationOriginLabel(conversation.origin)}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {conversation.rfqId ? (
            <Link
              to={`/workspace/rfq/${encodeURIComponent(conversation.rfqId)}`}
              className="text-meta font-semibold text-primary hover:underline"
            >
              Xem yêu cầu báo giá
            </Link>
          ) : null}
          {conversation.contractIds[0] ? (
            <Link
              to={`/contracts/${encodeURIComponent(conversation.contractIds[0])}`}
              className="text-meta font-semibold text-primary hover:underline"
            >
              Mở hợp đồng
            </Link>
          ) : null}
          {actions.isReadOnly ? (
            <StatusBadge variant="neutral">Chỉ đọc</StatusBadge>
          ) : null}
        </div>
      </header>

      {/* Binding notice + context banners */}
      <div className="space-y-2 border-b border-border-soft bg-surface-subtle px-5 py-3">
        <p className="text-caption font-medium text-text-secondary">
          {conversation.bindingNotice}
        </p>
        {actions.showRfqUpdatedBanner ? (
          <Banner variant="warning">
            Bên mua vừa cập nhật yêu cầu báo giá. Kiểm tra phiên bản mới nhất trước khi chốt số liệu.
          </Banner>
        ) : null}
        {actions.waitingForBuyerFirstReply && viewerIsBuyer ? (
          <Banner variant="info">
            Tin giới thiệu này hiện chỉ tổ chức bạn thấy. Gửi tin nhắn đầu tiên để mở trao đổi với bên bán.
          </Banner>
        ) : null}
      </div>

      {/* Messages feed */}
      <div className="space-y-4 p-5">
        {earliestSequence > 1 ? (
          <div className="text-center">
            <Button
              type="button"
              variant="outline"
              disabled={loadingOlder}
              onClick={() => void handleLoadOlder()}
            >
              <span>
                {loadingOlder ? "Đang tải tin cũ…" : "Tải tin nhắn cũ hơn"}
              </span>
            </Button>
          </div>
        ) : null}

        {allMessages.length === 0 ? (
          <p className="py-8 text-center text-meta text-text-muted">
            Chưa có tin nhắn nào trong cuộc trao đổi này.
          </p>
        ) : (
          allMessages.map((msg) => {
            if (msg.type === "SYSTEM") {
              return (
                <div
                  key={msg.messageId}
                  className="mx-auto max-w-lg rounded-md bg-surface-muted px-4 py-2 text-center text-caption text-text-secondary"
                >
                  <span>{systemEventLabel(msg.systemEvent)}</span>
                  {msg.contractId ? (
                    <>
                      {" · "}
                      <Link
                        to={`/contracts/${encodeURIComponent(msg.contractId)}`}
                        className="font-semibold text-primary hover:underline"
                      >
                        Xem hợp đồng
                      </Link>
                    </>
                  ) : null}
                </div>
              )
            }

            if (msg.type === "AUTO_INTRODUCTION" || msg.type === "LISTING_CARD") {
              const scoreBadge =
                msg.matchScore !== null && msg.matchScore !== undefined
                  ? `Phù hợp ${msg.matchScore.toLocaleString("vi-VN", {
                      maximumFractionDigits: 1,
                    })}/100`
                  : null
              return (
                <div
                  key={msg.messageId}
                  className="space-y-2 rounded-lg border border-border bg-surface-subtle p-4"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-caption font-semibold text-text-primary">
                      {msg.type === "AUTO_INTRODUCTION"
                        ? "Gợi ý tự động từ hệ thống"
                        : "Thẻ nguồn hàng đính kèm"}
                    </span>
                    {scoreBadge ? (
                      <StatusBadge variant="success">{scoreBadge}</StatusBadge>
                    ) : null}
                  </div>
                  {msg.text ? (
                    <p className="text-meta text-text-secondary">{msg.text}</p>
                  ) : null}
                  {msg.listingId ? (
                    <Link
                      to={`/listings/${encodeURIComponent(msg.listingId)}`}
                      className="inline-block text-caption font-semibold text-primary hover:underline"
                    >
                      Xem chi tiết nguồn hàng
                    </Link>
                  ) : null}
                </div>
              )
            }

            const isMine =
              Boolean(userId && msg.senderUserId === userId) ||
              msg.senderDisplayName === "Bạn"

            return (
              <div
                key={msg.messageId}
                className={isMine ? "flex justify-end" : "flex justify-start"}
              >
                <div
                  className={
                    isMine
                      ? "max-w-xl space-y-1 rounded-lg bg-primary-tint px-4 py-3 text-text-primary"
                      : "max-w-xl space-y-1 rounded-lg border border-border-soft bg-surface-subtle px-4 py-3 text-text-primary"
                  }
                >
                  <div className="flex items-center justify-between gap-3 text-caption text-text-secondary">
                    <span className="font-semibold">
                      {msg.senderDisplayName ?? (isMine ? "Bạn" : partnerName)}
                    </span>
                    <span className="whitespace-nowrap text-text-muted">
                      {vietnamTime(msg.createdAt).replace(" (giờ Việt Nam)", "")}
                    </span>
                  </div>
                  <p className="text-body-sm whitespace-pre-wrap">{msg.text}</p>
                </div>
              </div>
            )
          })
        )}
      </div>

      {/* Composer */}
      <footer className="border-t border-border-soft p-4">
        {actions.isReadOnly ? (
          <p className="text-center text-caption text-text-muted">
            Cuộc trao đổi đã chuyển sang chế độ chỉ đọc vì hợp đồng đã kết thúc.
          </p>
        ) : (
          <form onSubmit={(event) => void handleSend(event)} className="space-y-2">
            <div className="flex flex-col gap-2 sm:flex-row">
              <label htmlFor="chat-composer" className="sr-only">
                Nhập tin nhắn
              </label>
              <input
                id="chat-composer"
                type="text"
                value={draft}
                disabled={sendMutation.isPending}
                placeholder="Nhập nội dung trao đổi (không thay thế điều khoản hợp đồng)..."
                onChange={(event) => setDraft(event.target.value)}
                className="h-12 flex-1 rounded-md border border-border-strong bg-surface px-4 text-body text-text-primary outline-none focus:border-primary focus:ring-2 focus:ring-primary/20"
              />
              <Button
                type="submit"
                size="lg"
                disabled={sendMutation.isPending || !draft.trim()}
                className="w-full sm:w-auto"
              >
                <span>{sendMutation.isPending ? "Đang gửi…" : "Gửi"}</span>
              </Button>
            </div>
            {sendMutation.isError ? (
              <p role="alert" className="text-caption text-danger">
                {parseApiError(sendMutation.error).message}
              </p>
            ) : null}
          </form>
        )}
      </footer>
    </section>
  )
}
