import { useRef, useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { z } from "zod"
import { useFreshLogin } from "@/features/auth"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  inspectionErrorMessage,
  listInspectorAssignments,
  submitInspectionReport,
  uploadInspectionReportFile,
  type StoredReportFile,
} from "../api/inspections"
import {
  defaultSettlementResultDraft,
  validateSettlementResultDraft,
  type SettlementResultDraft,
} from "../lib/settlement-result"
import { InspectorAssignmentList } from "./inspector-assignment-list"
import { InspectionSettlementResultFields } from "./settlement-result-fields"

export function InspectorReportWorkbench({
  initialContractId = "",
  initialMilestoneId = "",
}: {
  initialContractId?: string
  initialMilestoneId?: string
}) {
  const toast = useToast()
  const cache = useQueryClient()
  const fresh = useFreshLogin(300)

  const [contractId, setContractId] = useState(initialContractId)
  const [milestoneId, setMilestoneId] = useState(initialMilestoneId)

  const [uploading, setUploading] = useState(false)
  const [uploadError, setUploadError] = useState("")
  const [uploadedFile, setUploadedFile] = useState<StoredReportFile | null>(null)
  const [reportFileId, setReportFileId] = useState("")
  const uploadKeyRef = useRef<string | undefined>(undefined)

  const [draft, setDraft] = useState<SettlementResultDraft>(() =>
    defaultSettlementResultDraft()
  )

  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState("")
  const [submitted, setSubmitted] = useState(false)
  const submitKeyRef = useRef<string | undefined>(undefined)

  const assignmentsQuery = useQuery({
    queryKey: ["inspector", "assignments"],
    queryFn: ({ signal }) => listInspectorAssignments(signal),
    retry: false,
  })
  const selectedAssignment = assignmentsQuery.data?.find(
    (item) =>
      item.contractId === contractId.trim() &&
      item.milestoneId === milestoneId.trim()
  )
  const isAssignmentClosed =
    selectedAssignment !== undefined && selectedAssignment.status !== "PENDING"

  const validPair =
    z.uuid().safeParse(contractId.trim()).success &&
    z.uuid().safeParse(milestoneId.trim()).success

  async function handleFileUpload(file: File | undefined) {
    if (!file) return
    setUploadError("")
    if (!validPair) {
      setUploadError("Nhập đúng UUID Hợp đồng và Đợt giao trước khi tải tệp.")
      return
    }
    if (!uploadKeyRef.current) uploadKeyRef.current = newIdempotencyKey()
    setUploading(true)
    try {
      const stored = await uploadInspectionReportFile(
        contractId.trim(),
        milestoneId.trim(),
        file,
        uploadKeyRef.current
      )
      uploadKeyRef.current = undefined
      setUploadedFile(stored)
      setReportFileId(stored.fileId)
      toast.add({ title: "Đã tải tệp biên bản giám định", type: "success" })
    } catch (failure) {
      uploadKeyRef.current = undefined
      setUploadError(inspectionErrorMessage(failure))
    } finally {
      setUploading(false)
    }
  }

  async function handleSubmitReport(event: React.FormEvent) {
    event.preventDefault()
    setSubmitError("")
    setSubmitted(false)

    if (!validPair) {
      setSubmitError("Mã hợp đồng và mã đợt giao phải là UUID hợp lệ.")
      return
    }
    if (!z.uuid().safeParse(reportFileId.trim()).success) {
      setSubmitError("Cần mã tệp biên bản (UUID) đã tải lên ở bước 1.")
      return
    }
    const validated = validateSettlementResultDraft(draft)
    if (!validated.ok) {
      setSubmitError(validated.error)
      return
    }

    const intent = {
      action: "inspect",
      contractId: contractId.trim(),
      step: "submit-report",
    }
    fresh.consumeIntent("inspect")
    if (!(await fresh.ensureFreshLogin(intent))) return

    if (!submitKeyRef.current) submitKeyRef.current = newIdempotencyKey()
    setSubmitting(true)
    try {
      await submitInspectionReport(
        contractId.trim(),
        milestoneId.trim(),
        {
          reportFileId: reportFileId.trim(),
          ...validated.value,
        },
        submitKeyRef.current
      )
      submitKeyRef.current = undefined
      setSubmitted(true)
      void cache.invalidateQueries({ queryKey: ["inspector", "assignments"] })
      toast.add({
        title: "Đã ký nộp biên bản giám định thành công",
        type: "success",
      })
    } catch (failure) {
      submitKeyRef.current = undefined
      setSubmitError(inspectionErrorMessage(failure))
      await fresh.handleStepUpError(failure, intent)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="space-y-6">
      <section className="space-y-3 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-base font-medium">Phân công của bạn</h2>
        <InspectorAssignmentList
          compact
          selected={{
            contractId: contractId.trim(),
            milestoneId: milestoneId.trim(),
          }}
          onSelect={(assignment) => {
            setContractId(assignment.contractId)
            setMilestoneId(assignment.milestoneId)
            setSubmitted(false)
          }}
        />
      </section>

      {isAssignmentClosed ? (
        <Banner
          role="status"
          variant={
            selectedAssignment.status === "SUBMITTED"
              ? "success"
              : selectedAssignment.status === "EXPIRED"
                ? "danger"
                : "info"
          }
        >
          {selectedAssignment.status === "SUBMITTED"
            ? "Biên bản giám định cho đợt giao này đã được nộp. Không thể chỉnh sửa hoặc nộp lại."
            : selectedAssignment.status === "EXPIRED"
              ? "Phân công giám định này đã quá hạn nộp biên bản."
              : "Phân công giám định này đã bị huỷ. Không cần nộp biên bản."}
        </Banner>
      ) : (
        <>
          <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-base font-medium">
          1. Chọn đợt giao & tải tệp biên bản
        </h2>
        <div className="grid gap-3 sm:grid-cols-2">
          <TextInput
            id="insp-contract-id"
            className="font-mono text-xs"
            label="Mã hợp đồng (contractId)"
            required
            value={contractId}
            onChange={(event) => {
              setContractId(event.target.value)
              setSubmitted(false)
            }}
          />
          <TextInput
            id="insp-milestone-id"
            className="font-mono text-xs"
            label="Mã đợt giao (milestoneId)"
            required
            value={milestoneId}
            onChange={(event) => {
              setMilestoneId(event.target.value)
              setSubmitted(false)
            }}
          />
        </div>

        <div className="space-y-2">
          <label
            htmlFor="insp-report-file"
            className="block text-caption text-text-primary"
          >
            Tệp biên bản giám định (JPEG, PNG hoặc PDF)
          </label>
          <input
            id="insp-report-file"
            type="file"
            accept="image/jpeg,image/png,application/pdf"
            disabled={uploading}
            className="w-full rounded-sm border-[0.5px] border-border bg-surface px-3 py-2 text-sm text-text-primary"
            onChange={(event) => void handleFileUpload(event.target.files?.[0])}
          />
        </div>

        {uploadedFile && (
          <div className="flex flex-wrap items-center gap-3 rounded-sm border border-border bg-page-bg px-3 py-2 text-xs">
            <span className="font-mono text-text-primary">
              reportFileId: {uploadedFile.fileId}
            </span>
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
                ? "Đã quét an toàn (READY)"
                : uploadedFile.status === "FAILED"
                  ? "Quét tệp thất bại"
                  : "Đang quét virus (PROCESSING)"}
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
        <h2 className="text-base font-medium">
          2. Số liệu giám định & ký nộp kết quả
        </h2>
        <form
          className="space-y-4"
          onSubmit={(event) => void handleSubmitReport(event)}
        >
          <TextInput
            id="insp-file-id"
            className="font-mono text-xs"
            label="Mã tệp biên bản (reportFileId)"
            required
            value={reportFileId}
            onChange={(event) => setReportFileId(event.target.value)}
          />

          <InspectionSettlementResultFields
            idPrefix="insp"
            draft={draft}
            onChange={setDraft}
            disabled={submitting || uploading}
          />

          {submitError && (
            <Banner role="alert" variant="danger">
              {submitError}
            </Banner>
          )}

          {submitted && (
            <Banner role="status" variant="success">
              Biên bản giám định đã được ghi nhận. Kết quả sẽ đồng bộ về hồ sơ vi phạm của hợp đồng.
            </Banner>
          )}

          <Button type="submit" disabled={submitting || uploading}>
            {submitting ? "Đang nộp biên bản…" : "Xác nhận & nộp biên bản"}
          </Button>
        </form>
      </section>
        </>
      )}
    </div>
  )
}
