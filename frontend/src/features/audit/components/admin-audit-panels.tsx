import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DatePicker } from "@/shared/ui/date-picker"
import { EmptyState } from "@/shared/ui/empty-state"
import { Modal } from "@/shared/ui/modal"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import {
  auditError,
  exportAuditRecordsCsv,
  type AuditSubjectType,
} from "../api/audit"
import {
  useAdminContractAuditTrail,
  useAdminContractVerification,
  useAdminGlobalAuditRecords,
  useVerifyGlobalAuditChain,
} from "../hooks/use-audit"
import { brokenReasonMessage, newestFirst } from "../lib/event-labels"
import { AuditChainSummary, AuditRecordList } from "./audit-trail-view"

const SUBJECT_OPTIONS: { value: AuditSubjectType | "ALL"; label: string }[] = [
  { value: "ALL", label: "Tất cả chủ thể" },
  { value: "CONTRACT", label: "Hợp đồng" },
  { value: "USER_PAIR", label: "Cặp người dùng" },
  { value: "SYSTEM", label: "Hệ thống" },
]

export function AdminContractAuditPanel({
  contractId,
  onChangeContractId,
}: {
  contractId: string
  onChangeContractId: (id: string) => void
}) {
  const [draft, setDraft] = useState(contractId)
  const activeId = contractId.trim()
  const trail = useAdminContractAuditTrail(activeId)
  const verification = useAdminContractVerification(activeId, Boolean(trail.data))

  const effectiveDraft =
    contractId && contractId !== draft && activeId === contractId
      ? contractId
      : draft

  function submit(e: React.FormEvent) {
    e.preventDefault()
    onChangeContractId(effectiveDraft.trim())
  }

  return (
    <div className="space-y-4">
      <form
        onSubmit={submit}
        className="flex flex-col gap-3 rounded-md border border-border bg-surface p-4 sm:flex-row sm:items-end"
      >
        <div className="min-w-0 flex-1">
          <TextInput
            id="admin-audit-contract-id"
            label="Mã hợp đồng (UUID)"
            placeholder="Nhập mã hợp đồng để tra cứu chuỗi bằng chứng"
            value={effectiveDraft}
            onChange={(e) => setDraft(e.target.value)}
          />
        </div>
        <Button type="submit" disabled={!effectiveDraft.trim()}>
          Tra cứu
        </Button>
      </form>

      {!activeId ? (
        <EmptyState
          icon="search"
          title="Chưa chọn hợp đồng"
          description="Nhập mã hợp đồng hoặc bấm vào một hợp đồng từ tab Toàn hệ thống."
        />
      ) : trail.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-28 w-full" />
          <Skeleton className="h-48 w-full" />
        </div>
      ) : trail.isError ? (
        <EmptyState
          icon="history"
          title={auditError(trail.error)}
          description="Kiểm tra lại mã hợp đồng hoặc thử tải lại sau."
          actionLabel="Thử lại"
          onAction={() => void trail.refetch()}
        />
      ) : (
        trail.data && (
          <>
            <AuditChainSummary
              currentRecordHash={trail.data.currentRecordHash}
              anchorStatus={
                verification.data?.anchorStatus ?? trail.data.anchorStatus
              }
              verification={verification.data}
              verifying={verification.isFetching}
              verifyError={verification.error}
              onVerify={() => void verification.refetch()}
            />
            <AuditRecordList
              records={newestFirst(trail.data.records)}
              mode="admin-contract"
              brokenRecordId={
                verification.data?.status === "BROKEN"
                  ? verification.data.brokenRecordId
                  : null
              }
              indexOffset={trail.data.records.length}
            />
          </>
        )
      )}
    </div>
  )
}

export function AdminGlobalAuditPanel({
  onOpenContract,
}: {
  onOpenContract: (contractId: string) => void
}) {
  const [subjectType, setSubjectType] = useState<AuditSubjectType | "ALL">("ALL")
  const [page, setPage] = useState(0)
  const toast = useToast()
  const [exportOpen, setExportOpen] = useState(false)
  const [exportFrom, setExportFrom] = useState(() => {
    const d = new Date()
    d.setUTCDate(d.getUTCDate() - 30)
    return d.toISOString().slice(0, 10)
  })
  const [exportTo, setExportTo] = useState(() =>
    new Date().toISOString().slice(0, 10)
  )
  const [exportContractId, setExportContractId] = useState("")
  const [exportBusy, setExportBusy] = useState(false)
  const [exportError, setExportError] = useState("")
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

  async function handleExportCsv() {
    if (exportBusy) return
    if (!exportFrom || !exportTo || exportTo < exportFrom) {
      setExportError("Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu.")
      return
    }
    setExportBusy(true)
    setExportError("")
    try {
      await exportAuditRecordsCsv({
        contractId: exportContractId.trim() || undefined,
        from: `${exportFrom}T00:00:00Z`,
        to: `${exportTo}T23:59:59Z`,
      })
      toast.add({
        title: "Đã xuất tệp CSV nhật ký bằng chứng",
        type: "success",
      })
      setExportOpen(false)
    } catch (failure) {
      setExportError(auditError(failure))
    } finally {
      setExportBusy(false)
    }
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
          <Button
            variant="outline"
            onClick={() => {
              setExportError("")
              setExportOpen(true)
            }}
          >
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

      <Modal
        open={exportOpen}
        onOpenChange={(open) => !exportBusy && setExportOpen(open)}
        title="Xuất CSV nhật ký bằng chứng"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={exportBusy}
              onClick={() => setExportOpen(false)}
            >
              <span>Đóng</span>
            </Button>
            <Button
              type="button"
              disabled={exportBusy}
              onClick={() => void handleExportCsv()}
            >
              <span>{exportBusy ? "Đang xuất…" : "Tải tệp CSV"}</span>
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          <p className="text-meta text-text-secondary">
            Tệp CSV mã hoá UTF-8 có BOM để mở đúng tiếng Việt trong Excel. Mỗi
            lần xuất sẽ ghi thêm một bản ghi kiểm toán không xoá được.
          </p>
          <div className="grid gap-3 sm:grid-cols-2">
            <DatePicker
              id="audit-export-from"
              label="Từ ngày"
              value={exportFrom}
              onChange={(e) => setExportFrom(e.target.value)}
            />
            <DatePicker
              id="audit-export-to"
              label="Đến ngày"
              value={exportTo}
              onChange={(e) => setExportTo(e.target.value)}
            />
          </div>
          <TextInput
            id="audit-export-contract"
            label="Mã hợp đồng (tuỳ chọn)"
            placeholder="Để trống để xuất toàn hệ thống"
            value={exportContractId}
            onChange={(e) => setExportContractId(e.target.value)}
          />
          {exportError ? (
            <Banner role="alert" variant="danger">
              {exportError}
            </Banner>
          ) : null}
        </div>
      </Modal>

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
        <Skeleton className="h-64 w-full" />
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
