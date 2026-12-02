import { useState } from "react"

import {
  OperatorOrgReviewsPanel,
  useOrgReviews,
} from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"

type StageFilter = "ALL" | "WAITING_MAKER" | "WAITING_CHECKER" | "APPROVED"

const STAGE_OPTIONS: { key: StageFilter; label: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "WAITING_MAKER", label: "Chờ bước 1" },
  { key: "WAITING_CHECKER", label: "Chờ bước 2" },
  { key: "APPROVED", label: "Đã duyệt" },
]

export function OperatorOrganizationsPage() {
  const [stage, setStage] = useState<StageFilter>("ALL")
  const query = useOrgReviews(stage === "ALL" ? undefined : stage, 0)

  return (
    <AppPageShell crumbs={[]}>
      <title>Duyệt tổ chức &amp; uỷ quyền — AgriContract</title>

      <PageHeader
        crumbs={[
          { label: "Vận hành", to: "/operations" },
          { label: "Duyệt tổ chức (2 bước)" },
        ]}
        title="Duyệt hồ sơ tổ chức &amp; uỷ quyền ký"
        subtitle="Quy trình 2 vận hành viên độc lập: người đề xuất bước 1 không được tự phê duyệt bước 2."
      />

      <SegmentedControl
        options={STAGE_OPTIONS}
        value={stage}
        onChange={(next) => setStage(next as StageFilter)}
        aria-label="Lọc hồ sơ tổ chức theo bước duyệt"
      />

      {query.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-36 w-full rounded-lg" />
          <Skeleton className="h-36 w-full rounded-lg" />
        </div>
      ) : query.isError ? (
        <ErrorState
          error={query.error}
          title="Chưa tải được hàng đợi duyệt tổ chức"
          onRetry={() => void query.refetch()}
        />
      ) : (
        <OperatorOrgReviewsPanel reviews={query.data?.content ?? []} />
      )}
    </AppPageShell>
  )
}
