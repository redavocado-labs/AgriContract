import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { EmptyState } from "@/shared/ui/empty-state"
import { StatusBadge } from "@/shared/ui/status-badge"
import type { Conversation } from "../api/conversations"
import { conversationOriginLabel } from "../lib/presentation"

interface ConversationListProps {
  conversations: Conversation[]
  activeId?: string
  viewerIsBuyer: boolean
}

export function ConversationList({
  conversations,
  activeId,
  viewerIsBuyer,
}: ConversationListProps) {
  if (conversations.length === 0) {
    return (
      <EmptyState
        icon="chat_bubble_outline"
        title="Chưa có cuộc trao đổi nào"
        description="Cuộc trao đổi sẽ tự mở khi bạn nhắn tin từ kết quả yêu cầu báo giá hoặc khi gửi đề nghị hợp đồng."
      />
    )
  }

  return (
    <nav
      aria-label="Danh sách cuộc trao đổi"
      className="divide-y divide-border-soft overflow-hidden rounded-lg border border-border bg-surface"
    >
      {conversations.map((conv) => {
        const isActive = conv.conversationId === activeId
        const partnerName = viewerIsBuyer
          ? conv.sellerOrganizationName ?? "Tổ chức bên bán"
          : conv.buyerOrganizationName ?? "Tổ chức bên mua"
        const unreadText = `${conv.unread} mới`

        return (
          <Link
            key={conv.conversationId}
            to={`/workspace/messages/${encodeURIComponent(conv.conversationId)}`}
            className={cn(
              "block space-y-1.5 px-4 py-3.5 transition-colors",
              isActive ? "bg-primary-tint" : "hover:bg-surface-subtle"
            )}
          >
            <div className="flex items-center justify-between gap-2">
              <span className="truncate text-body-sm font-semibold text-text-primary">
                {partnerName}
              </span>
              {conv.unread > 0 ? (
                <StatusBadge variant="info">{unreadText}</StatusBadge>
              ) : conv.status === "READ_ONLY" ? (
                <StatusBadge variant="neutral">Chỉ đọc</StatusBadge>
              ) : null}
            </div>
            <div className="flex items-center justify-between gap-2 text-caption text-text-secondary">
              <span className="truncate">
                {conversationOriginLabel(conv.origin)}
              </span>
              {conv.lastMessageAt ? (
                <span className="shrink-0 whitespace-nowrap text-text-muted">
                  {vietnamTime(conv.lastMessageAt).replace(" (giờ Việt Nam)", "")}
                </span>
              ) : null}
            </div>
          </Link>
        )
      })}
    </nav>
  )
}
