import { useRef, useState } from "react"
import { Link } from "react-router-dom"

import { newIdempotencyKey } from "@/shared/api/client"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { useAuthStore } from "@/shared/auth/auth-store"
import { cn } from "@/shared/lib/utils"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Button, buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Pagination } from "@/shared/ui/pagination"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  useMarkNotificationsRead,
  useMyNotifications,
} from "../hooks/use-notifications"
import { getNotificationAvailableActions } from "../lib/available-actions"
import {
  notificationCopy,
  notificationErrorMessage,
  notificationTarget,
} from "../lib/presentation"

type FilterMode = "all" | "unread"

export function NotificationListPanel() {
  const authenticated = useAuthStore((state) => state.authenticated)
  const roles = useAuthStore((state) => state.roles)
  const toast = useToast()
  const [filter, setFilter] = useState<FilterMode>("all")
  const [page, setPage] = useState(0)

  const query = useMyNotifications({
    unread: filter === "unread" ? true : undefined,
    page,
    size: 20,
  })
  const markRead = useMarkNotificationsRead()

  const unreadCount = query.data?.unreadCount ?? 0
  const items = query.data?.content ?? []
  const markAllKey = useIdempotentKey(`mark-all:${unreadCount}`)
  const itemKeysRef = useRef<Map<string, string>>(new Map())

  function getItemKey(notificationId: string): string {
    const existing = itemKeysRef.current.get(notificationId)
    if (existing) return existing
    const next = newIdempotencyKey()
    itemKeysRef.current.set(notificationId, next)
    return next
  }

  async function handleMarkAllRead() {
    try {
      await markRead.mutateAsync({ idempotencyKey: markAllKey.getKey() })
      markAllKey.reset()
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
      await markRead.mutateAsync({
        notificationIds: [notificationId],
        idempotencyKey: getItemKey(notificationId),
      })
      itemKeysRef.current.delete(notificationId)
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
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="flex flex-col gap-3 border-b border-border-soft pb-4 sm:flex-row sm:flex-wrap sm:items-center sm:justify-between">
        <div className="flex flex-wrap items-center gap-2">
          <h2
            id="notifications-list-heading"
            className="text-h2 font-bold text-text-primary"
          >
            Hộp thông báo
          </h2>
          {query.data ? (
            unreadCount > 0 ? (
              <StatusBadge variant="info">{`${unreadCount} chưa đọc`}</StatusBadge>
            ) : (
              <StatusBadge variant="neutral">Đã đọc hết</StatusBadge>
            )
          ) : null}
        </div>

        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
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
            className="self-start sm:self-auto"
          />
          <Button
            type="button"
            variant="outline"
            disabled={unreadCount === 0 || markRead.isPending}
            onClick={() => void handleMarkAllRead()}
            className="w-full sm:w-auto"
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
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được danh sách thông báo"
          onRetry={() => void query.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          plain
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
            const target = notificationTarget(item, roles)
            const actions = getNotificationAvailableActions(
              item,
              authenticated,
              roles
            )
            const unread = item.readAt === null

            return (
              <li
                key={item.notificationId}
                className={cn(
                  "grid gap-3 py-4 first:pt-1 last:pb-1 md:grid-cols-[minmax(0,1fr)_auto] md:items-center",
                  unread && "-mx-3 rounded-md bg-primary-tint/30 px-3"
                )}
              >
                <div className="min-w-0 space-y-1.5">
                  <div className="flex flex-col items-start gap-1.5 sm:flex-row sm:flex-wrap sm:items-center sm:gap-2">
                    <div className="flex items-center gap-2">
                      {unread ? (
                        <>
                          <span
                            aria-hidden="true"
                            className="size-2 shrink-0 rounded-full bg-primary"
                          />
                          <span className="sr-only">Chưa đọc</span>
                        </>
                      ) : null}
                      <h3 className="text-h3 font-bold text-text-primary">
                        {copy.title}
                      </h3>
                    </div>
                    <StatusBadge variant={copy.variant}>
                      {copy.categoryLabel}
                    </StatusBadge>
                  </div>
                  <p className="text-meta text-text-secondary">
                    {copy.description}
                  </p>
                  <p className="whitespace-nowrap text-caption text-text-muted">
                    {vietnamDateTimeShort(item.createdAt)}
                  </p>
                </div>

                <div className="flex shrink-0 flex-row flex-wrap gap-2 sm:flex-row sm:flex-wrap sm:items-center">
                  {actions.canMarkRead ? (
                    <Button
                      type="button"
                      variant="ghost"
                      disabled={markRead.isPending}
                      onClick={() =>
                        void handleMarkOneRead(item.notificationId)
                      }
                      className="grow sm:grow-0"
                    >
                      <span>Đánh dấu đã đọc</span>
                    </Button>
                  ) : null}
                  {actions.canOpenTarget && target ? (
                    <Link
                      to={target.href}
                      onClick={() => {
                        if (actions.canMarkRead) {
                          void handleMarkOneRead(item.notificationId)
                        }
                      }}
                      className={cn(
                        buttonVariants({ variant: "outline" }),
                        "grow sm:grow-0"
                      )}
                    >
                      <span>{target.label}</span>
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
