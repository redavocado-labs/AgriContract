import { useState } from "react"
import { Link } from "react-router-dom"

import { useAuthStore } from "@/shared/auth/auth-store"
import { cn } from "@/shared/lib/utils"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  isNotificationInboxEnabled,
  notificationCapabilities,
} from "../api/capabilities"
import {
  useMarkNotificationsRead,
  useMyNotifications,
} from "../hooks/use-notifications"
import { getNotificationAvailableActions } from "../lib/available-actions"
import {
  notificationCopy,
  notificationErrorMessage,
  notificationTargetHref,
} from "../lib/presentation"

type FilterMode = "all" | "unread"

export function NotificationListPanel() {
  const authenticated = useAuthStore((state) => state.authenticated)
  const toast = useToast()
  const [filter, setFilter] = useState<FilterMode>("all")
  const [page, setPage] = useState(0)

  const inboxEnabled = isNotificationInboxEnabled()
  const query = useMyNotifications({
    unread: filter === "unread" ? true : undefined,
    page,
    size: 20,
  })
  const markRead = useMarkNotificationsRead()

  if (!inboxEnabled) {
    return (
      <section
        aria-labelledby="notifications-list-heading"
        className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
      >
        <h2
          id="notifications-list-heading"
          className="text-h3 font-bold text-text-primary"
        >
          Hộp thông báo
        </h2>
        <Banner variant="info">{notificationCapabilities.inbox.reason}</Banner>
      </section>
    )
  }

  const unreadCount = query.data?.unreadCount ?? 0
  const items = query.data?.content ?? []

  async function handleMarkAllRead() {
    try {
      await markRead.mutateAsync(undefined)
      toast.add({
        title: "Đã đánh dấu tất cả thông báo là đã đọc",
        type: "success",
      })
    } catch (failure) {
      toast.add({
        title: notificationErrorMessage(failure),
        type: "error",
      })
    }
  }

  async function handleMarkOneRead(notificationId: string) {
    try {
      await markRead.mutateAsync([notificationId])
    } catch (failure) {
      toast.add({
        title: notificationErrorMessage(failure),
        type: "error",
      })
    }
  }

  return (
    <section
      aria-labelledby="notifications-list-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border-soft pb-4">
        <div className="flex flex-wrap items-center gap-2">
          <h2
            id="notifications-list-heading"
            className="text-h3 font-bold text-text-primary"
          >
            Hộp thông báo
          </h2>
          {unreadCount > 0 ? (
            <StatusBadge variant="info">{`${unreadCount} chưa đọc`}</StatusBadge>
          ) : (
            <StatusBadge variant="neutral">Đã đọc hết</StatusBadge>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <SegmentedControl
            options={[
              { key: "all", label: "Tất cả" },
              { key: "unread", label: "Chưa đọc" },
            ]}
            value={filter}
            onChange={(value) => {
              setFilter(value as FilterMode)
              setPage(0)
            }}
            aria-label="Lọc trạng thái thông báo"
          />
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={unreadCount === 0 || markRead.isPending}
            onClick={() => void handleMarkAllRead()}
          >
            <span className="ms text-base" aria-hidden="true">
              done_all
            </span>
            <span>Đánh dấu đọc hết</span>
          </Button>
        </div>
      </div>

      {query.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-18 w-full" />
          <Skeleton className="h-18 w-full" />
          <Skeleton className="h-18 w-full" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách thông báo"
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="notifications_none"
          title={
            filter === "unread"
              ? "Không có thông báo chưa đọc"
              : "Chưa có thông báo nào"
          }
          description={
            filter === "unread"
              ? "Bạn đã xem hết các cập nhật mới nhất."
              : "Khi hợp đồng, đợt giao hàng hoặc ký quỹ có thay đổi, thông báo sẽ hiện ở đây."
          }
        />
      ) : (
        <ul className="divide-y divide-border-soft">
          {items.map((item) => {
            const copy = notificationCopy(item.type)
            const href = notificationTargetHref(item)
            const actions = getNotificationAvailableActions(item, authenticated)
            const unread = item.readAt === null

            return (
              <li
                key={item.notificationId}
                className={cn(
                  "grid gap-3 py-4 first:pt-1 last:pb-1 md:grid-cols-[minmax(0,1fr)_auto] md:items-center",
                  unread && "rounded-md bg-primary-tint/30 px-3 -mx-3"
                )}
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    {unread ? (
                      <span
                        aria-label="Chưa đọc"
                        className="size-2 shrink-0 rounded-full bg-primary"
                      />
                    ) : null}
                    <h3 className="text-body-sm font-semibold text-text-primary">
                      {copy.title}
                    </h3>
                    <StatusBadge variant={copy.variant}>
                      {copy.categoryLabel}
                    </StatusBadge>
                  </div>
                  <p className="text-meta text-text-secondary">
                    {copy.description}
                  </p>
                  <p className="text-caption text-text-muted">
                    {vietnamTime(item.createdAt)}
                  </p>
                </div>

                <div className="flex shrink-0 flex-wrap items-center gap-2">
                  {actions.canMarkRead ? (
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      disabled={markRead.isPending}
                      onClick={() =>
                        void handleMarkOneRead(item.notificationId)
                      }
                    >
                      <span>Đã đọc</span>
                    </Button>
                  ) : null}
                  {actions.canOpenTarget && href ? (
                    <Link
                      to={href}
                      onClick={() => {
                        if (actions.canMarkRead) {
                          void markRead.mutateAsync([item.notificationId])
                        }
                      }}
                      className={buttonVariants({
                        variant: "outline",
                        size: "sm",
                      })}
                    >
                      <span>
                        {item.milestoneId ? "Xem đợt giao" : "Xem hợp đồng"}
                      </span>
                    </Link>
                  ) : null}
                </div>
              </li>
            )
          })}
        </ul>
      )}

      {query.data && query.data.totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={query.data.totalPages}
          onPageChange={(nextPage) => setPage(nextPage - 1)}
        />
      ) : null}
    </section>
  )
}
