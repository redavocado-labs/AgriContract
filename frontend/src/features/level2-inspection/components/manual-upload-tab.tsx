import { LEVEL2_COMMISSION_STATUS_LABEL } from "../lib/level2-status"
import { useRef, useState } from "react"
import {
  defaultSettlementResultDraft,
  InspectionSettlementResultFields,
  validateSettlementResultDraft,
  type StoredReportFile,
  type SettlementResultDraft,
} from "@/features/inspections"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { ExternalVerificationStatus } from "../api/level2-intake"
import {
  useLevel2Commissions,
  useSubmitLevel2ManualReport,
  useUploadLevel2ManualFile,
} from "../hooks/use-level2-intake"
import { level2ErrorMessage } from "../lib/errors"
import {
  EXTERNAL_VERIFICATION_OPTIONS,
  selectableManualCommissions,
} from "../lib/level2-status"

export function ManualUploadTab() {
  const toast = useToast()
  const commissions = useLevel2Commissions(undefined, true)
  const uploadMut = useUploadLevel2ManualFile()
  const submitMut = useSubmitLevel2ManualReport()

  const [commissionId, setCommissionId] = useState("")
  const [uploadedFile, setUploadedFile] = useState<StoredReportFile | null>(null)
  const [uploadError, setUploadError] = useState("")
  const [draft, setDraft] = useState<SettlementResultDraft>(() =>
    defaultSettlementResultDraft()
  )
  const [externalVerification, setExternalVerification] = useState<
    "" | ExternalVerificationStatus
  >("")
  const [submitError, setSubmitError] = useState("")
  const [submitted, setSubmitted] = useState(false)
  const uploadKeyRef = useRef<string | undefined>(undefined)
  const submitKeyRef = useRef<string | undefined>(undefined)

  if (commissions.isPending) return <SkeletonPanel className="h-64" />
  if (commissions.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void commissions.refetch()}
      >
        {level2ErrorMessage(commissions.error)}
      </Banner>
    )

  const eligible = selectableManualCommissions(commissions.data ?? [])
  if (eligible.length === 0)
    return (
      <EmptyState
        title="Không có hồ sơ cần tải lên thủ công"
        description="Chỉ các hồ sơ ở trạng thái REQUESTED hoặc CASE_ID_CONFIRMED mới tải báo cáo thủ công."
      />
    )

  const selected = eligible.find((c) => c.commissionId === commissionId)

  async function handleFileSelect(file: File | undefined) {
    if (!file) return
    setUploadError("")
    if (!commissionId) {
      setUploadError("Chọn hồ sơ yêu cầu trước khi tải tệp báo cáo.")
      return
    }
    if (!uploadKeyRef.current) uploadKeyRef.current = newIdempotencyKey()
    try {
      const stored = await uploadMut.mutateAsync({
        commissionId,
        file,
        idempotencyKey: uploadKeyRef.current,
      })
      uploadKeyRef.current = undefined
      setUploadedFile(stored)
      toast.add({ title: "Đã tải tệp báo cáo lên hệ thống", type: "success" })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) uploadKeyRef.current = undefined
      setUploadError(level2ErrorMessage(failure))
    }
  }

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setSubmitError("")
    setSubmitted(false)

    if (!commissionId) {
      setSubmitError("Vui lòng chọn hồ sơ yêu cầu giám định.")
      return
    }
    if (!uploadedFile?.fileId) {
      setSubmitError("Vui lòng tải lên tệp báo cáo (PDF/JPG/PNG) trước.")
      return
    }
    const validated = validateSettlementResultDraft(draft)
    if (!validated.ok) {
      setSubmitError(validated.error)
      return
    }
    if (!submitKeyRef.current) submitKeyRef.current = newIdempotencyKey()
    try {
      await submitMut.mutateAsync({
        commissionId,
        fileId: uploadedFile.fileId,
        normalizedResult: validated.value,
        ...(externalVerification
          ? { externalVerificationStatus: externalVerification }
          : {}),
        idempotencyKey: submitKeyRef.current,
      })
      submitKeyRef.current = undefined
      setSubmitted(true)
      setUploadedFile(null)
      toast.add({
        title: "Đã xác nhận báo cáo giám định cấp 2",
        type: "success",
      })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) submitKeyRef.current = undefined
      setSubmitError(level2ErrorMessage(failure))
    }
  }

  const busy = uploadMut.isPending || submitMut.isPending

  return (
    <div className="space-y-5">
      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h3 font-bold text-text-primary">
          1. Chọn hồ sơ & tải tệp báo cáo
        </h2>
        <SelectDropdown
          id="l2-manual-commission"
          label="Hồ sơ yêu cầu giám định"
          required
          disabled={busy}
          value={commissionId || null}
          placeholder="Chọn hồ sơ đang chờ báo cáo"
          options={eligible.map((c) => ({
            value: c.commissionId,
            label: `${c.org} · HĐ ${c.contractId.slice(0, 8)} · ${c.caseId ?? LEVEL2_COMMISSION_STATUS_LABEL[c.status]}`,
          }))}
          onChange={(val) => {
            setCommissionId(val ?? "")
            setUploadedFile(null)
            setSubmitted(false)
          }}
        />

        {selected && (
          <div className="rounded-sm border border-border bg-page-bg px-3 py-2 text-xs text-text-secondary">
            Tổ chức giám định theo hợp đồng:{" "}
            <span className="font-medium text-text-primary">{selected.org}</span>{" "}
            (tự lấy từ hồ sơ, không nhập tay).
          </div>
        )}

        <div className="space-y-2">
          <label
            htmlFor="l2-manual-file"
            className="block text-caption text-text-primary"
          >
            Tệp báo cáo giám định (PDF, JPG hoặc PNG, tối đa 10 MB)
          </label>
          <input
            id="l2-manual-file"
            type="file"
            accept="application/pdf,image/jpeg,image/png"
            disabled={busy}
            className="w-full rounded-sm border-[0.5px] border-border bg-surface px-3 py-2 text-sm text-text-primary"
            onChange={(event) => void handleFileSelect(event.target.files?.[0])}
          />
        </div>

        {uploadedFile && (
          <div className="flex flex-wrap items-center gap-3 rounded-sm border border-border bg-page-bg px-3 py-2 text-xs">
            <span className="text-text-primary">Đã tải tệp báo cáo</span>
            <StatusBadge
              variant={
                uploadedFile.status === "READY"
                  ? "success"
                  : uploadedFile.status === "FAILED"
                    ? "danger"
                    : "warning"
              }
            >
              {uploadedFile.status === "READY"
                ? "Tệp an toàn"
                : uploadedFile.status === "FAILED"
                  ? "Quét tệp thất bại"
                  : "Đang kiểm tra tệp"}
            </StatusBadge>
          </div>
        )}

        {uploadError && (
          <Banner role="alert" variant="danger">
            {uploadError}
          </Banner>
        )}
      </section>

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h3 font-bold text-text-primary">
          2. Nhập kết quả chuẩn hoá & duyệt báo cáo
        </h2>
        <form
          className="space-y-4"
          onSubmit={(event) => void handleSubmit(event)}
        >
          <InspectionSettlementResultFields
            idPrefix="l2-manual"
            draft={draft}
            onChange={setDraft}
            disabled={busy}
          />

          <SelectDropdown
            id="l2-manual-ext-verify"
            label="Trạng thái kiểm tra trên cổng tổ chức (không bắt buộc)"
            disabled={busy}
            value={externalVerification}
            options={EXTERNAL_VERIFICATION_OPTIONS.map((opt) => ({
              value: opt.value,
              label: opt.label,
            }))}
            onChange={(val) =>
              setExternalVerification(
                (val ?? "") as "" | ExternalVerificationStatus
              )
            }
          />

          {submitError && (
            <Banner role="alert" variant="danger">
              {submitError}
            </Banner>
          )}

          {submitted && (
            <Banner role="status" variant="success">
              Đã ghi nhận và xác nhận báo cáo giám định cấp 2 thủ công.
            </Banner>
          )}

          <Button type="submit" disabled={busy}>
            {submitMut.isPending ? "Đang xác nhận…" : "Xác nhận & duyệt báo cáo"}
          </Button>
        </form>
      </section>
    </div>
  )
}
