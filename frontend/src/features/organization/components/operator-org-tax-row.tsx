import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { OrgReview } from "../api/organizations"
import { useRecheckReviewTaxCode } from "../hooks/use-organizations"
import { taxMethodLabel, taxStatusMeta } from "../lib/org-presentation"
import { OperatorOrgManualTaxForm } from "./operator-org-manual-tax-form"

interface OperatorOrgTaxRowProps {
  review: OrgReview
}

export function OperatorOrgTaxRow({ review }: OperatorOrgTaxRowProps) {
  const toast = useToast()
  const [manualOpen, setManualOpen] = useState(false)
  const recheckTaxMutation = useRecheckReviewTaxCode()
  const taxMeta = review.taxVerification
    ? taxStatusMeta(review.taxVerification.taxStatus)
    : null

  async function handleRecheckTax() {
    try {
      const result = await recheckTaxMutation.mutateAsync(review.reviewId)
      toast.add({
        title: `Đã tra lại MST ${result.taxCode}: ${taxStatusMeta(result.taxStatus).label}`,
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <div className="space-y-3 py-3.5">
      <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
        <div className="min-w-0 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-caption font-semibold text-text-primary">
              Đối chiếu mã số thuế
            </span>
            {taxMeta ? (
              <StatusBadge variant={taxMeta.variant}>
                {taxMeta.label}
              </StatusBadge>
            ) : (
              <StatusBadge variant="warning">
                Chưa có kết quả tra cứu
              </StatusBadge>
            )}
          </div>
          {review.taxVerification ? (
            <p className="truncate text-caption text-text-secondary">
              {[
                taxMethodLabel(review.taxVerification.method),
                review.taxVerification.source,
                vietnamTime(review.taxVerification.checkedAt).replace(
                  " (giờ Việt Nam)",
                  ""
                ),
                review.taxVerification.lookupReference
                  ? `Mã: ${review.taxVerification.lookupReference}`
                  : null,
              ]
                .filter(Boolean)
                .join(" · ")}
            </p>
          ) : (
            <p className="text-caption text-text-muted">
              Cần tra lại sổ thuế hoặc ghi nhận kết quả tra tay trên cổng Cục Thuế trước khi duyệt.
            </p>
          )}
        </div>

        {review.stage !== "APPROVED" && review.stage !== "REJECTED" ? (
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="outline"
              disabled={recheckTaxMutation.isPending}
              onClick={() => void handleRecheckTax()}
            >
              <span className="ms text-base">refresh</span>
              <span>Tra lại MST</span>
            </Button>
            <Button
              type="button"
              variant="outline"
              onClick={() => setManualOpen((open) => !open)}
            >
              <span>
                {manualOpen ? "Đóng form tra tay" : "Ghi kết quả tra tay"}
              </span>
            </Button>
          </div>
        ) : null}
      </div>

      {manualOpen ? (
        <OperatorOrgManualTaxForm
          review={review}
          onClose={() => setManualOpen(false)}
        />
      ) : null}
    </div>
  )
}
