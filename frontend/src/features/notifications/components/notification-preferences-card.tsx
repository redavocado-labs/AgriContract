import { useState } from "react"

import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Checkbox } from "@/shared/ui/checkbox"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import type { NotificationChannelKey } from "../api/notifications"
import {
  useNotificationPreferences,
  useUpdateNotificationPreferences,
} from "../hooks/use-notifications"
import {
  NOTIFICATION_CHANNEL_META,
  notificationErrorMessage,
} from "../lib/presentation"

const CHANNEL_ORDER: NotificationChannelKey[] = [
  "contract",
  "delivery",
  "dispute",
  "money",
]

export function NotificationPreferencesCard() {
  const toast = useToast()
  const query = useNotificationPreferences()
  const update = useUpdateNotificationPreferences()
  const [inlineError, setInlineError] = useState<string | null>(null)

  const currentEmail = query.data?.email
  const contractKey = useIdempotentKey(
    `pref:contract:${String(currentEmail?.contract)}`
  )
  const deliveryKey = useIdempotentKey(
    `pref:delivery:${String(currentEmail?.delivery)}`
  )
  const disputeKey = useIdempotentKey(
    `pref:dispute:${String(currentEmail?.dispute)}`
  )
  const moneyKey = useIdempotentKey(
    `pref:money:${String(currentEmail?.money)}`
  )
  const channelKeys: Record<NotificationChannelKey, typeof contractKey> = {
    contract: contractKey,
    delivery: deliveryKey,
    dispute: disputeKey,
    money: moneyKey,
  }

  async function toggleChannel(key: NotificationChannelKey, checked: boolean) {
    if (!query.data || update.isPending) return
    setInlineError(null)
    const next = {
      email: {
        ...query.data.email,
        [key]: checked,
      },
    }
    const keyTracker = channelKeys[key]
    try {
      await update.mutateAsync({
        body: next,
        idempotencyKey: keyTracker.getKey(),
      })
      keyTracker.reset()
      toast.add({
        title: checked
          ? `Đã bật email nhóm ${NOTIFICATION_CHANNEL_META[key].label}`
          : `Đã tắt email nhóm ${NOTIFICATION_CHANNEL_META[key].label}`,
        type: "success",
      })
    } catch (failure) {
      setInlineError(notificationErrorMessage(failure))
    }
  }

  return (
    <section
      aria-labelledby="notification-preferences-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="space-y-1">
        <h2
          id="notification-preferences-heading"
          className="text-h2 font-bold text-text-primary"
        >
          Nhận thông báo qua email
        </h2>
        <p className="text-caption text-text-secondary">
          Chọn nhóm sự kiện bạn muốn nhận bản sao qua email. Thông báo trong app
          vẫn luôn được ghi nhận đầy đủ.
        </p>
      </div>

      {inlineError ? (
        <Banner role="alert" variant="danger">
          {inlineError}
        </Banner>
      ) : null}

      {query.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-12 w-full" />
          <Skeleton className="h-12 w-full" />
          <Skeleton className="h-12 w-full" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được tuỳ chọn email"
          onRetry={() => void query.refetch()}
        />
      ) : query.data ? (
        <div className="divide-y divide-border-soft">
          {CHANNEL_ORDER.map((key) => {
            const meta = NOTIFICATION_CHANNEL_META[key]
            return (
              <div key={key} className="space-y-1 py-3 first:pt-0 last:pb-0">
                <Checkbox
                  checked={query.data.email[key]}
                  disabled={update.isPending}
                  onCheckedChange={(checked) =>
                    void toggleChannel(key, Boolean(checked))
                  }
                  label={meta.label}
                />
                <p className="pl-7 text-caption text-text-secondary">
                  {meta.description}
                </p>
              </div>
            )
          })}
        </div>
      ) : null}

      <Banner variant="info">
        Mã OTP, thông báo pháp lý và email có thời hạn xử lý luôn được gửi,
        không thể tắt.
      </Banner>
    </section>
  )
}
