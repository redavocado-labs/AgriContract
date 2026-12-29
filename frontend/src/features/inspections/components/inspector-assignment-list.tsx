import { useState } from "react"
import { useQuery } from "@tanstack/react-query"

import { parseApiError } from "@/shared/api/errors"
import { TwoColumn } from "@/shared/layout"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { NextStep } from "@/shared/ui/next-step"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"
import { StatTile } from "@/shared/ui/stat-tile"
import {
  listInspectorAssignments,
  type InspectorAssignment,
} from "../api/inspections"
import {
  CompactInspectorAssignmentList,
  InspectorAssignmentRow,
} from "./inspector-assignment-row"

type StatusFilter = "ALL" | "PENDING" | "SUBMITTED" | "OTHER"

/** issue 749: the inspector picks one of their own assignments instead of typing ids. */
export function InspectorAssignmentList({
  selected,
  onSelect,
  compact = false,
}: {
  selected?: { contractId: string; milestoneId: string }
  onSelect: (assignment: InspectorAssignment) => void
  compact?: boolean
}) {
  const [filter, setFilter] = useState<StatusFilter>("ALL")
  const query = useQuery({
    queryKey: ["inspector", "assignments"],
    queryFn: ({ signal }) => listInspectorAssignments(signal),
    retry: false,
  })

  if (query.isPending) {
    if (compact) return <SkeletonCard className="h-24" />
    return (
      <div className="space-y-6" role="status" aria-label="Đang tải phân công giám định">
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-3">
          <SkeletonCard className="h-24" />
          <SkeletonCard className="h-24" />
          <SkeletonCard className="col-span-2 h-24 lg:col-span-1" />
        </div>
        <SkeletonPanel className="h-64" />
      </div>
    )
  }

  if (query.isError) {
    if (compact) {
      return (
        <Banner variant="danger">
          {parseApiError(query.error).status === 403
            ? "Chỉ giám định viên mới xem được danh sách phân công."
            : "Chưa tải được danh sách phân công. Vẫn có thể nhập mã hợp đồng và mã đợt giao bên dưới."}
        </Banner>
      )
    }
    return (
      <ErrorState
        error={query.error}
        title="Chưa tải được danh sách phân công"
        forbiddenTitle="Không có quyền truy cập"
        forbiddenDescription="Chỉ giám định viên mới xem được danh sách phân công."
        onRetry={() => void query.refetch()}
      />
    )
  }

  const rows = [...query.data].sort((a, b) =>
    a.status === b.status
      ? Date.parse(a.reportDueAt) - Date.parse(b.reportDueAt)
      : a.status === "PENDING"
        ? -1
        : b.status === "PENDING"
          ? 1
          : 0
  )

  if (compact) {
    return (
      <CompactInspectorAssignmentList
        rows={rows}
        selected={selected}
        onSelect={onSelect}
      />
    )
  }

  const pendingRows = rows.filter((r) => r.status === "PENDING")
  const submittedRows = rows.filter((r) => r.status === "SUBMITTED")
  const otherRows = rows.filter(
    (r) => r.status !== "PENDING" && r.status !== "SUBMITTED"
  )
  const nextPending = pendingRows[0]

  const filtered = rows.filter((r) => {
    if (filter === "PENDING") return r.status === "PENDING"
    if (filter === "SUBMITTED") return r.status === "SUBMITTED"
    if (filter === "OTHER") return r.status !== "PENDING" && r.status !== "SUBMITTED"
    return true
  })

  return (
    <div className="space-y-6">
      {nextPending ? (
        <NextStep
          tone="action"
          heading={`Nộp biên bản cho hợp đồng ${nextPending.contractId.slice(0, 8)}`}
          detail={`Đợt giao ${nextPending.milestoneId.slice(0, 8)} · Hạn nộp ${vietnamDateTimeShort(nextPending.reportDueAt)}`}
          cta="Nộp biên bản"
          onAction={() => onSelect(nextPending)}
        />
      ) : null}

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-3">
        <StatTile
          label="Chờ nộp biên bản"
          value={String(pendingRows.length)}
          tone={pendingRows.length > 0 ? "warn" : "ok"}
          note={pendingRows.length > 0 ? "Ưu tiên hạn gần nhất" : "Không có hồ sơ chờ"}
        />
        <StatTile
          label="Đã nộp biên bản"
          value={String(submittedRows.length)}
          tone="ok"
          note="Đã chuyển cho trọng tài"
        />
        <div className="col-span-2 lg:col-span-1">
          <StatTile
            label="Quá hạn / đã huỷ"
            value={String(otherRows.length)}
            tone={otherRows.length > 0 ? "fail" : undefined}
            note={`Trên tổng ${rows.length} phân công`}
          />
        </div>
      </div>

      <TwoColumn
        aside={
          <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
            <h2 className="text-h3 font-bold text-text-primary">
              Nguyên tắc giám định độc lập
            </h2>
            <ul className="space-y-2.5 text-meta text-text-secondary">
              <li className="flex items-start gap-2">
                <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                  visibility_off
                </span>
                <span>
                  Giám định mù: không hiển thị tên bên mua, bên bán, cáo buộc hay
                  điểm uy tín.
                </span>
              </li>
              <li className="flex items-start gap-2">
                <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                  science
                </span>
                <span>
                  Đo thực tế độ ẩm, tạp chất, tỷ lệ hạt đen vỡ và khối lượng lô
                  hàng tại kho.
                </span>
              </li>
              <li className="flex items-start gap-2">
                <span className="ms mt-0.5 text-base text-primary" aria-hidden="true">
                  verified_user
                </span>
                <span>
                  Tải biên bản có dấu xác nhận trước hạn; hệ thống ghi nhận vào
                  nhật ký bằng chứng bất biến.
                </span>
              </li>
            </ul>
          </section>
        }
      >
        <section className="overflow-hidden rounded-lg border border-border bg-surface">
          <div className="flex flex-col gap-3 border-b border-border-soft px-5 py-4 sm:flex-row sm:items-center sm:justify-between">
            <div className="space-y-0.5">
              <h2 className="text-h2 font-bold text-text-primary">
                Danh sách phân công
              </h2>
              <p className="text-caption text-text-secondary">
                Sắp xếp ưu tiên phân công đang chờ và gần hạn nộp nhất lên đầu.
              </p>
            </div>
            <SegmentedControl
              value={filter}
              onChange={(key) => setFilter(key as StatusFilter)}
              options={[
                { key: "ALL", label: `Tất cả (${rows.length})` },
                { key: "PENDING", label: `Chờ nộp (${pendingRows.length})` },
                { key: "SUBMITTED", label: `Đã nộp (${submittedRows.length})` },
                ...(otherRows.length > 0
                  ? [{ key: "OTHER", label: `Khác (${otherRows.length})` }]
                  : []),
              ]}
            />
          </div>

          {!filtered.length ? (
            <div className="p-5">
              <EmptyState
                plain
                icon="assignment_turned_in"
                title={
                  rows.length === 0
                    ? "Chưa có phân công giám định"
                    : "Không có phân công trong mục này"
                }
                description={
                  rows.length === 0
                    ? "Khi hệ thống phân công một lô hàng cần giám định độc lập, hồ sơ sẽ hiển thị tại đây."
                    : "Chuyển sang mục Tất cả để xem các phân công khác."
                }
              />
            </div>
          ) : (
            <div className="divide-y divide-border-soft">
              {filtered.map((row) => (
                <InspectorAssignmentRow
                  key={row.commissionId}
                  row={row}
                  onSelect={onSelect}
                />
              ))}
            </div>
          )}
        </section>
      </TwoColumn>
    </div>
  )
}
