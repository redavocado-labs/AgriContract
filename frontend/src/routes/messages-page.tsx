import { Link, useParams } from "react-router-dom"

import {
  ConversationList,
  ConversationThread,
  useConversation,
  useConversationMessages,
  useMyConversations,
} from "@/features/conversations"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"

export function MessagesPage() {
  const { conversationId } = useParams()
  const { roles } = useAuthStore()
  const viewerIsBuyer = roles.includes("BUYER")

  const listQuery = useMyConversations(0)
  const conversations = listQuery.data?.content ?? []
  const selectedId = conversationId ?? conversations[0]?.conversationId ?? ""

  const detailQuery = useConversation(selectedId)
  const messagesQuery = useConversationMessages(selectedId)

  return (
    <AppPageShell crumbs={[]}>
      <title>Tin nhắn trao đổi — AgriContract</title>

      <PageHeader
        title="Tin nhắn trao đổi"
        subtitle="Trao đổi trực tiếp với đối tác theo yêu cầu báo giá và hợp đồng. Mọi tin nhắn được lưu làm bằng chứng."
      />

      {listQuery.isPending ? (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-[320px_minmax(0,1fr)]">
          <Skeleton className="h-72 w-full rounded-lg" />
          <Skeleton className="h-96 w-full rounded-lg" />
        </div>
      ) : listQuery.isError ? (
        <ErrorState
          error={listQuery.error}
          title="Chưa tải được danh sách tin nhắn"
          onRetry={() => void listQuery.refetch()}
        />
      ) : conversations.length === 0 ? (
        <EmptyState
          icon="chat_bubble_outline"
          title="Chưa có cuộc trao đổi nào"
          description="Khi bạn mở trao đổi từ yêu cầu báo giá hoặc gửi đề nghị hợp đồng, cuộc trò chuyện sẽ xuất hiện tại đây."
        />
      ) : (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-[320px_minmax(0,1fr)]">
          <div className={conversationId ? "hidden lg:block" : "block"}>
            <ConversationList
              conversations={conversations}
              activeId={selectedId}
              viewerIsBuyer={viewerIsBuyer}
            />
          </div>

          <div className={conversationId ? "block space-y-3" : "hidden lg:block"}>
            {conversationId ? (
              <Link
                to="/workspace/messages"
                className="inline-flex items-center gap-1 text-meta font-semibold text-primary lg:hidden"
              >
                <span className="ms text-lg">arrow_back</span>
                <span>Danh sách cuộc trao đổi</span>
              </Link>
            ) : null}

            {detailQuery.isPending || messagesQuery.isPending ? (
              <Skeleton className="h-96 w-full rounded-lg" />
            ) : detailQuery.isError ? (
              <ErrorState
                error={detailQuery.error}
                title="Chưa tải được cuộc trao đổi"
                onRetry={() => void detailQuery.refetch()}
              />
            ) : messagesQuery.isError ? (
              <ErrorState
                error={messagesQuery.error}
                title="Chưa tải được nội dung tin nhắn"
                onRetry={() => void messagesQuery.refetch()}
              />
            ) : detailQuery.data ? (
              <ConversationThread
                conversation={detailQuery.data}
                messages={messagesQuery.data ?? []}
                viewerIsBuyer={viewerIsBuyer}
              />
            ) : null}
          </div>
        </div>
      )}
    </AppPageShell>
  )
}
