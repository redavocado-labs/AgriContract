import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { FactGrid } from "@/shared/ui/fact-grid"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  decidePlotReview,
  PLOT_REVIEW_NOTE_MAX,
  plotReviewDecisions,
  type PlotReviewDecision,
  type PlotReviewDetail,
} from "../api/plot-reviews"
import {
  formatHectares,
  formatPercent,
  geoRiskLabel,
  plotReviewDecisionLabel,
  plotReviewReasonLabel,
  plotReviewStatusLabel,
  plotReviewStatusVariant,
  verificationLevelLabel,
} from "../lib/presentation"
import PlotMap from "./plot-map"
import { plotReviewError } from "../lib/errors"


const decisionVariant: Record<PlotReviewDecision, "default" | "outline" | "destructive"> = {
  ACCEPT: "default",
  REQUEST_EVIDENCE: "outline",
  CONFIRM_RISK: "destructive",
}

/**
 * UC12 (D104): both plots on a map, the overlap share, the seller's evidence, past decisions, and the Operator's
 * decision with a required note. A retry after a network failure reuses the same Idempotency-Key, so it cannot
 * apply twice; a new decision gets a new key.
 */
export function PlotReviewPanel({ review }: { review: PlotReviewDetail }) {
  const toast = useToast()
  const cache = useQueryClient()
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const [busy, setBusy] = useState<PlotReviewDecision | null>(null)
  const attempt = useRef<{ decision: PlotReviewDecision; note: string; key: string } | null>(null)
  const open = review.status === "OPEN" || review.status === "NEEDS_EVIDENCE"
  const trimmed = note.trim()

  async function decide(decision: PlotReviewDecision) {
    if (busy || !open) return
    if (!trimmed) {
      setError("Cần ghi chú cho mọi quyết định.")
      return
    }
    if (attempt.current?.decision !== decision || attempt.current.note !== trimmed)
      attempt.current = { decision, note: trimmed, key: newIdempotencyKey() }
    setBusy(decision)
    setError("")
    try {
      const updated = await decidePlotReview(review.reviewId, decision, trimmed, attempt.current.key)
      attempt.current = null
      setNote("")
      cache.setQueryData(["plot-review", review.reviewId], updated)
      toast.add({ title: `Đã ghi nhận: ${plotReviewDecisionLabel[decision]}`, type: "success" })
    } catch (failure) {
      setError(plotReviewError(failure))
      // a refused request changed nothing; only a lost answer keeps its key for the retry
      if (parseApiError(failure).status >= 400 && parseApiError(failure).status < 500) attempt.current = null
    } finally {
      await cache.invalidateQueries({ queryKey: ["plot-reviews"] })
      setBusy(null)
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <h2 className="text-h2 font-bold text-text-primary">{review.householdLabel}</h2>
          <p className="text-sm text-text-secondary">
            Mở lúc {vietnamTime(review.openedAt)}
          </p>
        </div>
        <StatusBadge variant={plotReviewStatusVariant[review.status]}>
          {plotReviewStatusLabel[review.status]}
        </StatusBadge>
      </div>
      <div className="flex flex-wrap gap-2">
        {review.reasons.map((reason) => (
          <StatusBadge key={reason} variant="warning">{plotReviewReasonLabel[reason]}</StatusBadge>
        ))}
      </div>

      <PlotMap plot={review.plot} others={review.overlappingPlots} />

      <FactGrid columns={3} variant="plain" items={[
        { label: "Diện tích khai báo", value: formatHectares(review.plot.areaHectares) },
        { label: "Phần chồng lớn nhất", value: formatPercent(review.overlapPercent) },
        { label: "Rủi ro rừng", value: review.geoRiskLevel ? geoRiskLabel[review.geoRiskLevel] : "Chưa có kết quả" },
        { label: "Mức xác minh", value: verificationLevelLabel[review.verificationLevel] },
        { label: "Trích lục địa chính", value: review.cadastralExtractFileId ? "Đã nộp" : "Chưa nộp" },
        {
          label: "Ảnh thực địa",
          value: review.fieldPhotoVerifiedAt ? `Đã xác minh ${vietnamTime(review.fieldPhotoVerifiedAt)}` : "Chưa có",
        },
      ]} />

      {review.overlappingPlots.length > 0 && (
        <section className="space-y-2">
          <h3 className="text-sm font-medium">Lô của người bán khác</h3>
          <ul className="space-y-1 text-sm">
            {review.overlappingPlots.map((other) => (
              <li key={other.registryEntryId} className="flex flex-wrap justify-between gap-2">
                <span className="break-words">{other.householdLabel}</span>
                <span className="text-text-secondary">
                  {formatHectares(other.areaHectares)} · chồng {formatPercent(other.overlapPercent)}
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}

      {review.history.length > 0 && (
        <section className="space-y-2">
          <h3 className="text-sm font-medium">Lịch sử quyết định</h3>
          <ol className="space-y-2 text-sm">
            {review.history.map((entry, index) => (
              <li key={`${entry.decidedAt}-${index}`} className="rounded-sm border border-border p-3">
                <div className="font-medium">{plotReviewDecisionLabel[entry.decision]}</div>
                <div className="text-caption text-text-secondary">{vietnamTime(entry.decidedAt)}</div>
                <p className="mt-1 whitespace-pre-wrap break-words">{entry.note}</p>
              </li>
            ))}
          </ol>
        </section>
      )}

      {open ? (
        <section className="space-y-3" aria-label="Quyết định">
          <Textarea
            id="plot-review-note"
            label="Ghi chú cho quyết định"
            required
            maxLength={PLOT_REVIEW_NOTE_MAX}
            value={note}
            onChange={(event) => setNote(event.target.value)}
            placeholder="Ví dụ: hộ chung vườn, đã đối chiếu trích lục…"
          />
          <p className="text-caption text-text-secondary">
            Kết quả chỉ là nhãn cho bên mua, không chặn nguồn hàng. “Yêu cầu bổ sung” gửi email cho bên bán kèm ghi chú.
          </p>
          {error && <Banner variant="warning" role="alert">{error}</Banner>}
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
            {plotReviewDecisions.map((decision) => (
              <Button
                key={decision}
                variant={decisionVariant[decision]}
                disabled={busy !== null}
                onClick={() => void decide(decision)}
              >
                {busy === decision ? "Đang gửi…" : plotReviewDecisionLabel[decision]}
              </Button>
            ))}
          </div>
        </section>
      ) : (
        <Banner variant="info">Hồ sơ đã được kết luận.</Banner>
      )}
    </div>
  )
}
