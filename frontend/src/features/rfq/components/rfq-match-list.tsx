import { Link, useNavigate } from "react-router-dom"

import { useOpenRfqConversation } from "@/features/conversations"
import { provinceNameByCode, useProvinces } from "@/features/listings"
import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { Button, buttonVariants } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { RfqMatchItem } from "../api/rfq"
import {
  eudrStatusMeta,
  formatKg,
  MATCH_CRITERION_LABEL,
  rfqError,
} from "../lib/presentation"

interface RfqMatchListProps {
  rfqId: string
  matches: RfqMatchItem[]
}

export function RfqMatchList({ rfqId, matches }: RfqMatchListProps) {
  const navigate = useNavigate()
  const toast = useToast()
  const openChat = useOpenRfqConversation()
  const provincesQuery = useProvinces()

  async function handleStartChat(listingId: string) {
    try {
      const conv = await openChat.mutateAsync({ rfqId, listingId })
      navigate(`/workspace/messages/${encodeURIComponent(conv.conversationId)}`)
    } catch (err) {
      toast.add({ title: rfqError(err), type: "error" })
    }
  }

  if (matches.length === 0) {
    return (
      <EmptyState
        icon="search_off"
        title="Chưa có nguồn hàng nào đạt ngưỡng phù hợp (75/100)"
        description="Bạn có thể nới giá trần, chỉ số chất lượng hoặc bỏ lọc tỉnh để mở rộng kết quả."
      />
    )
  }

  return (
    <div className="space-y-4">
      {matches.map((match) => {
        const eudr = eudrStatusMeta(match.listing.eudrStatus)
        const priceLabel = `${formatDecimalVnd(
          String(match.listing.askingUnitPrice)
        )} ₫/kg`
        const provinces = match.listing.plotProvinceCodes
          .map((code) => provinceNameByCode(provincesQuery.data, code))
          .join(", ")
        const scoreLabel = `Phù hợp ${match.displayScore.toLocaleString("vi-VN", {
          maximumFractionDigits: 1,
        })} / 100`
        const reputationLabel =
          match.sellerReputation?.score !== null &&
          match.sellerReputation?.score !== undefined
            ? `Uy tín ${match.sellerReputation.score}/100`
            : "Chưa có điểm uy tín"

        return (
          <article
            key={match.listingId}
            className="overflow-hidden rounded-lg border border-border bg-surface transition-colors hover:border-border-strong"
          >
            <div className="grid grid-cols-1 gap-5 p-5 lg:grid-cols-[minmax(0,1fr)_232px]">
              <div className="space-y-3">
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge variant="success">{scoreLabel}</StatusBadge>
                  <StatusBadge variant={eudr.variant}>{eudr.label}</StatusBadge>
                </div>

                <div className="space-y-1">
                  <h3 className="text-h3 font-bold text-text-primary">
                    {match.listing.productName}
                  </h3>
                  <p className="text-meta text-text-secondary">
                    {`${match.sellerOrganizationName ?? "Tổ chức bên bán"} · ${reputationLabel}${provinces ? ` · ${provinces}` : ""}`}
                  </p>
                </div>

                <details className="pt-1">
                  <summary className="cursor-pointer text-caption font-semibold text-primary select-none hover:underline">
                    Xem chi tiết chấm điểm (5 tiêu chí)
                  </summary>
                  <div className="mt-3 divide-y divide-border-soft rounded-md border border-border-soft bg-surface-subtle px-4">
                    {match.criteria.map((c) => {
                      const pointsText = `${c.points.toLocaleString("vi-VN", {
                        maximumFractionDigits: 1,
                      })}/${c.maxPoints}`
                      return (
                        <div
                          key={c.criterion}
                          className="grid grid-cols-1 gap-1 py-2.5 text-caption sm:grid-cols-[128px_52px_minmax(0,1fr)] sm:items-baseline sm:gap-3"
                        >
                          <span className="font-semibold text-text-primary">
                            {MATCH_CRITERION_LABEL[c.criterion]}
                          </span>
                          <span className="font-mono font-semibold whitespace-nowrap text-primary sm:text-right">
                            {pointsText}
                          </span>
                          <span className="text-text-secondary">
                            {c.detail ?? "—"}
                          </span>
                        </div>
                      )
                    })}
                  </div>
                </details>
              </div>

              <div className="flex flex-col justify-between gap-4 border-t border-border-soft pt-4 lg:border-t-0 lg:border-l lg:pt-0 lg:pl-5">
                <div className="space-y-1">
                  <div className="text-caption text-text-muted">Giá chào</div>
                  <div className="text-money font-bold tabular-nums whitespace-nowrap text-text-primary">
                    {priceLabel}
                  </div>
                  <div className="text-caption whitespace-nowrap text-text-secondary">
                    {`Còn ${formatKg(match.listing.quantityAvailable)}`}
                  </div>
                  <div className="text-caption whitespace-nowrap text-text-muted">
                    {`Tối thiểu ${formatKg(match.listing.minOrderQuantity)}`}
                  </div>
                </div>

                <div className="space-y-2">
                  <Link
                    to={`/contracts/new?listingId=${encodeURIComponent(match.listingId)}&rfqId=${encodeURIComponent(rfqId)}`}
                    className={buttonVariants({
                      size: "lg",
                      className: "w-full",
                    })}
                  >
                    <span>Gửi đề nghị</span>
                  </Link>
                  <Button
                    type="button"
                    variant="outline"
                    className="w-full"
                    disabled={openChat.isPending}
                    onClick={() => void handleStartChat(match.listingId)}
                  >
                    <span>Nhắn tin bên bán</span>
                  </Button>
                  <Link
                    to={`/listings/${encodeURIComponent(match.listingId)}`}
                    className="block py-1 text-center text-meta font-semibold text-primary hover:underline"
                  >
                    Xem tin bán
                  </Link>
                </div>
              </div>
            </div>
          </article>
        )
      })}
    </div>
  )
}
