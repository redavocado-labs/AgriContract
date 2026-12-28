import { Button } from "@/shared/ui/button"
import type { OrgReviewActions } from "../lib/org-available-actions"

interface OperatorOrgReviewFooterProps {
  actions: OrgReviewActions
  proposePending: boolean
  approvePending: boolean
  approveDisabled: boolean
  onPropose: (outcome: "APPROVE" | "REJECT") => void
  onApprove: (approve: boolean) => void
}

export function OperatorOrgReviewFooter({
  actions,
  proposePending,
  approvePending,
  approveDisabled,
  onPropose,
  onApprove,
}: OperatorOrgReviewFooterProps) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 border-t border-border-soft bg-surface-subtle px-5 py-3.5">
      <p className="text-caption text-text-secondary">
        {actions.blockedSameOperator
          ? "Bạn là người đề xuất bước 1 — cần vận hành viên khác phê duyệt bước 2."
          : actions.canPropose
            ? "Đề xuất sẽ chuyển sang vận hành viên thứ 2 kiểm tra độc lập."
            : "Kiểm tra tài liệu và đề xuất bước 1 trước khi phê duyệt."}
      </p>
      <div className="flex w-full flex-wrap gap-2 sm:w-auto [&>button]:grow sm:[&>button]:grow-0">
        {actions.canPropose ? (
          <>
            <Button
              type="button"
              variant="destructive"
              disabled={proposePending}
              onClick={() => onPropose("REJECT")}
            >
              <span>Đề xuất từ chối</span>
            </Button>
            <Button
              type="button"
              disabled={proposePending}
              onClick={() => onPropose("APPROVE")}
            >
              <span>Đề xuất duyệt (Bước 1)</span>
            </Button>
          </>
        ) : null}
        {actions.canApprove ? (
          <>
            <Button
              type="button"
              variant="outline"
              disabled={approvePending}
              onClick={() => onApprove(false)}
            >
              <span>Trả về bước 1</span>
            </Button>
            <Button
              type="button"
              disabled={approvePending || approveDisabled}
              onClick={() => onApprove(true)}
            >
              <span>Phê duyệt đề xuất (Bước 2)</span>
            </Button>
          </>
        ) : null}
      </div>
    </div>
  )
}
