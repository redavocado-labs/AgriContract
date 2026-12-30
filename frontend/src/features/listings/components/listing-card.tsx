import { useState } from "react"
import { Link } from "react-router-dom"

import { cn } from "@/shared/lib/utils"
import { buttonVariants } from "@/shared/ui/button"
import { IconButton } from "@/shared/ui/icon-button"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { StatusBadge } from "@/shared/ui/status-badge"

type EudrScreeningStatus = "PASS" | "VERIFYING" | "NOT_PASS" | "INCONCLUSIVE"

const eudrMeta: Record<
  EudrScreeningStatus,
  { label: string; variant: "success" | "warning" | "danger" | "neutral" }
> = {
  PASS: { label: "Đạt sàng lọc rừng", variant: "success" },
  VERIFYING: { label: "Đang xác minh biến động", variant: "warning" },
  NOT_PASS: { label: "Chưa đạt sàng lọc EUDR", variant: "danger" },
  INCONCLUSIVE: { label: "Chưa đủ dữ liệu", variant: "neutral" },
}

interface ListingCardProps {
  id: string
  title: string
  sellerName?: string
  region?: string | null
  quantityAvailableKg: number
  minOrderKg?: number | null
  unitPriceVnd: string | number
  unitLabel?: string
  statusLabel?: string
  statusVariant?: "success" | "info" | "warning" | "neutral"
  imageUrl?: string | null
  eudrStatus?: EudrScreeningStatus | null
  reputationScore?: number | null
  reputationLocked?: boolean
  reputationUnknown?: boolean
  sellerReputationHref?: string
  to?: string
  saved?: boolean
  onToggleSave?: () => void
  isOwnOrganization?: boolean
  className?: string
}

function formatKg(kg: number): string {
  return `${new Intl.NumberFormat("vi-VN").format(kg)} kg`
}

function ListingCard({
  id,
  title,
  sellerName,
  region,
  quantityAvailableKg,
  minOrderKg,
  unitPriceVnd,
  unitLabel = "₫/kg",
  statusLabel,
  statusVariant = "neutral",
  imageUrl,
  eudrStatus,
  reputationScore,
  reputationLocked = false,
  reputationUnknown = false,
  sellerReputationHref,
  to,
  saved = false,
  onToggleSave,
  isOwnOrganization = false,
  className,
}: ListingCardProps) {
  // an uploaded image answers 404 until its virus scan passes
  const [brokenUrl, setBrokenUrl] = useState<string | null>(null)
  const detailHref = to ?? `/listings/${encodeURIComponent(id)}`
  const eudr = eudrStatus ? eudrMeta[eudrStatus] : null
  const qtyText =
    minOrderKg != null
      ? `Còn ${formatKg(quantityAvailableKg)} · Tối thiểu ${formatKg(minOrderKg)}`
      : `Còn ${formatKg(quantityAvailableKg)}`
  const subtitleParts = [sellerName, region].filter(Boolean)

  return (
    <article
      data-slot="listing-card"
      className={cn(
        "grid grid-cols-[72px_minmax(0,1fr)] gap-4 rounded-lg border border-border bg-surface p-5 lg:grid-cols-[112px_minmax(0,1fr)_232px] lg:items-center",
        className
      )}
    >
      {/* Thumbnail */}
      <div className="flex size-18 shrink-0 items-center justify-center overflow-hidden rounded-md bg-surface-muted lg:size-28">
        {imageUrl && imageUrl !== brokenUrl ? (
          <img
            src={imageUrl}
            onError={() => setBrokenUrl(imageUrl)}
            alt={title}
            className="size-full object-cover"
            loading="lazy"
            referrerPolicy="no-referrer"
          />
        ) : (
          <span className="ms text-3xl text-text-muted" aria-hidden="true">
            eco
          </span>
        )}
      </div>

      {/* Main info */}
      <div className="min-w-0 space-y-1.5">
        <h3 className="text-h3 font-bold text-text-primary">
          <Link to={detailHref} className="hover:text-primary hover:underline">
            {title}
          </Link>
        </h3>
        {subtitleParts.length > 0 ? (
          <div className="text-meta text-text-secondary">
            {subtitleParts.join(" · ")}
          </div>
        ) : null}
        <div className="text-caption text-text-muted tabular-nums">
          {qtyText}
        </div>
        <div className="flex flex-wrap items-center gap-2 pt-1">
          {isOwnOrganization ? (
            <StatusBadge variant="info">Của tổ chức bạn</StatusBadge>
          ) : null}
          {statusLabel ? (
            <StatusBadge variant={statusVariant}>{statusLabel}</StatusBadge>
          ) : null}
          {eudr ? (
            <StatusBadge variant={eudr.variant}>{eudr.label}</StatusBadge>
          ) : null}
          {typeof reputationScore === "number" ? (
            <>
              <StatusBadge variant="neutral">
                {`Điểm uy tín ${reputationScore}/100`}
              </StatusBadge>
              {reputationLocked ? (
                <StatusBadge variant="danger">Đang bị khoá giao dịch</StatusBadge>
              ) : null}
            </>
          ) : reputationUnknown ? (
            <StatusBadge variant="neutral">Chưa có điểm uy tín</StatusBadge>
          ) : null}
        </div>
        {sellerReputationHref ? (
          <div className="pt-1">
            <Link
              to={sellerReputationHref}
              className="text-caption font-semibold text-primary hover:underline"
            >
              Xem uy tín bên bán
            </Link>
          </div>
        ) : null}
      </div>

      {/* Price + actions */}
      <div className="col-span-full flex flex-col gap-3 border-t border-border-soft pt-3 lg:col-span-1 lg:border-t-0 lg:border-l lg:pt-0 lg:pl-5">
        <div className="flex items-baseline justify-between gap-2 lg:flex-col lg:items-end lg:gap-0.5">
          <div className="text-money font-bold text-text-primary whitespace-nowrap tabular-nums">
            <MoneyDisplay amount={unitPriceVnd} unit={unitLabel} sign="neutral" />
          </div>
        </div>

        <div className="flex items-center gap-2">
          <Link
            to={detailHref}
            aria-label={`Xem chi tiết ${title}`}
            className={cn(
              buttonVariants({
                variant: "default",
                size: "default",
              }),
              "min-w-0 flex-1"
            )}
          >
            <span>Xem chi tiết</span>
          </Link>
          {onToggleSave ? (
            <IconButton
              icon="bookmark"
              aria-label={saved ? "Bỏ lưu" : "Lưu tin"}
              aria-pressed={saved}
              onClick={onToggleSave}
              className={cn(
                "shrink-0",
                saved
                  ? "border-primary bg-primary text-primary-foreground hover:bg-primary-hover"
                  : undefined
              )}
            />
          ) : null}
        </div>
      </div>
    </article>
  )
}

export { ListingCard }
export type { EudrScreeningStatus, ListingCardProps }
