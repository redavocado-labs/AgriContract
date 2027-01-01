import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { auditError, type AuditSubjectType } from "../api/audit"
import {
  useAdminGlobalAuditRecords,
  useVerifyGlobalAuditChain,
} from "../hooks/use-audit"
import { brokenReasonMessage } from "../lib/event-labels"
import { AuditExportModal } from "./audit-export-modal"
import { AuditRecordList } from "./audit-record-list"

const SUBJECT_OPTIONS: { value: AuditSubjectType | "ALL"; label: string }[] = [
  { value: "ALL", label: "Tất cả chủ thể" },
  { value: "CONTRACT", label: "Hợp đồng" },
  { value: "USER_PAIR", label: "Cặp người dùng" },
  { value: "ORGANIZATION_PAIR", label: "Cặp tổ chức" },
  { value: "USER", label: "Người dùng" },
  { value: "SYSTEM", label: "Hệ thống" },
]

export function AdminGlobalAuditPanel({
  onOpenContract,
  openContractId,
}: {
  onOpenContract: (contractId: string) => void
  openContractId?: string
}) {
  const [subjectType, setSubjectType] = useState<AuditSubjectType | "ALL">("ALL")
  const [page, setPage] = useState(0)
  const [exportOpen, setExportOpen] = useState(false)
  const list = useAdminGlobalAuditRecords(
    subjectType === "ALL" ? "" : subjectType,
    page,
    20
  )
  const verify = useVerifyGlobalAuditChain()

  function changeFilter(next: string | null) {
    setSubjectType((next ?? "ALL") as AuditSubjectType | "ALL")
    setPage(0)
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3 rounded-md border border-border bg-surface p-4">
        <div className="w-full sm:w-56">
          <SelectDropdown
            id="admin-audit-subject-filter"
            label="Lọc theo chủ thể"
            value={subjectType}
            onChange={changeFilter}
            options={SUBJECT_OPTIONS}
          />
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" onClick={() => setExportOpen(true)}>
            <span aria-hidden="true" className="ms text-base">
              download
            </span>
            <span>Xuất CSV</span>
          </Button>
          <Button
            variant="outline"
            disabled={verify.isPending}
            onClick={() => verify.mutate()}
          >
            <span>
              {verify.isPending ? "Đang kiểm tra toàn chuỗi…" : "Kiểm tra toàn chuỗi"}
            </span>
          </Button>
        </div>
      </div>

      <AuditExportModal
        open={exportOpen}
        onOpenChange={setExportOpen}
        subjectType={subjectType === "ALL" ? undefined : subjectType}
        openContractId={openContractId}
      />

      {verify.isError && (
        <Banner role="alert" variant="danger">
          {auditError(verify.error)}
        </Banner>
      )}

      {verify.data && (
        <Banner
          role={verify.data.status === "BROKEN" ? "alert" : "status"}
          variant={verify.data.status === "INTACT" ? "success" : "danger"}
        >
          {verify.data.status === "INTACT" ? (
            <span className="inline-flex items-center gap-1.5">
              <span className="ms text-base" aria-hidden="true">
                check_circle
              </span>
              <span>
                Toàn chuỗi nguyên vẹn ({verify.data.checkedRecords} bản ghi ·
                kiểm lúc {vietnamTime(verify.data.checkedAt)})
              </span>
            </span>
          ) : (
            <div className="space-y-1">
              <p className="inline-flex items-center gap-1.5 font-medium">
                <span className="ms text-base" aria-hidden="true">
                  cancel
                </span>
                <span>
                  Toàn chuỗi bị hỏng — {brokenReasonMessage(verify.data.brokenReason)}
                </span>
              </p>
              {verify.data.brokenRecordId && (
                <p className="font-mono text-xs break-all">
                  Bản ghi hỏng: {verify.data.brokenRecordId}
                </p>
              )}
            </div>
          )}
        </Banner>
      )}

      {list.isPending ? (
        <SkeletonPanel className="h-64" />
      ) : list.isError ? (
        <EmptyState
          icon="error"
          title={auditError(list.error)}
          description="Không thể tải danh sách bản ghi toàn hệ thống."
          actionLabel="Thử lại"
          onAction={() => void list.refetch()}
        />
      ) : (
        list.data && (
          <>
            <AuditRecordList
              records={list.data.content}
              mode="admin-global"
              brokenRecordId={
                verify.data?.status === "BROKEN"
                  ? verify.data.brokenRecordId
                  : null
              }
              onSelectContract={onOpenContract}
            />
            {list.data.totalPages > 0 && (
              <Pagination
                page={list.data.page + 1}
                totalPages={list.data.totalPages}
                onPageChange={(next) => setPage(next - 1)}
              />
            )}
          </>
        )
      )}
    </div>
  )
}
